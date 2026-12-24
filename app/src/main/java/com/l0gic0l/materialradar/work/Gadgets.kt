package com.l0gic0l.materialradar.work

import android.content.Context
import android.content.Intent
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.MoonDay
import com.l0gic0l.materialradar.core.Polar
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.data.Air
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Weather
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZonedDateTime
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The weather the way Gadgetbridge takes it. It does not say much about its fields; what they mean, and what the
 * watches make of them, is written down in docs/superpowers/specs/2026-12-23-gadgetbridge-design.md.
 */
object GadgetWeather {
    const val ACTION = "nodomain.freeyourgadget.gadgetbridge.ACTION_GENERIC_WEATHER"

    /** As far as any of the watches goes. */
    private const val HOURS = 72
    private const val DAYS = 14

    /** Seconds after which the air may have become another. */
    private const val AIR_LASTS = 6 * 3600

    /** Null as long as there is no forecast that reaches to [now]. */
    fun json(place: Place, report: Report, now: Instant): JsonObject? {
        val f = report.forecast ?: return null
        val today = f.daysFrom(now, 1).firstOrNull() ?: return null
        val n = f.nowAt(now)
        val hours = f.hoursFrom(now)
        return buildJsonObject {
            put("timestamp", n.time)
            put("location", place.name)
            put("latitude", place.at.lat)
            put("longitude", place.at.lon)
            put("isCurrentLocation", if (place.isHere) 1 else 0)
            put("currentTemp", kelvin(n.temp))
            put("feelsLikeTemp", kelvin(n.feels))
            put("currentConditionCode", condition(n.code))
            put("currentCondition", Condition.of(n.code).label(n.day))
            put("currentHumidity", n.humidity)
            put("dewPoint", kelvin(n.dew))
            put("pressure", tenths(n.pressure))
            put("cloudCover", n.cloud)
            wind(n.wind, n.windFrom)
            n.visibility?.let { put("visibility", tenths(it)) }
            n.uv?.let { put("uvIndex", tenths(it)) }
            put("todayMaxTemp", kelvin(today.high))
            put("todayMinTemp", kelvin(today.low))
            // This stands for today, and rain that is over is nothing to wait for.
            (hours.takeWhile { it.time < today.time + 86400 }.mapNotNull { it.chance }.maxOrNull() ?: today.chance)?.let { put("precipProbability", it) }
            sunAndMoon(f, today, place.at)
            report.air?.takeIf { now.epochSecond - report.airAt < AIR_LASTS }?.let(::air)?.let { put("airQuality", it) }
            putJsonArray("hourly") {
                for (h in hours.take(HOURS)) addJsonObject {
                    put("timestamp", h.time)
                    put("temp", kelvin(h.temp))
                    put("conditionCode", condition(h.code))
                    put("humidity", h.humidity)
                    put("dewPoint", kelvin(h.dew))
                    put("pressure", tenths(h.pressure))
                    put("cloudCover", h.cloud)
                    wind(h.wind, h.windFrom)
                    h.uv?.let { put("uvIndex", tenths(it)) }
                    h.chance?.let { put("precipProbability", it) }
                }
            }
            putJsonArray("forecasts") {
                for (d in f.daysFrom(now, 1 + DAYS).drop(1)) addJsonObject {
                    put("maxTemp", kelvin(d.high))
                    put("minTemp", kelvin(d.low))
                    put("conditionCode", condition(d.code))
                    f.hoursOf(d).takeIf { it.isNotEmpty() }?.let { own -> put("humidity", own.map { it.humidity }.average().roundToInt()) }
                    wind(d.wind, d.windFrom)
                    d.uv?.let { put("uvIndex", tenths(it)) }
                    d.chance?.let { put("precipProbability", it) }
                    sunAndMoon(f, d, place.at)
                }
            }
        }
    }

    /** The code OpenWeatherMap would give for a WMO code. */
    fun condition(wmo: Int): Int {
        val c = Condition.of(wmo)
        fun from(light: Int) = light + c.strength - 1
        return when (c.sky) {
            Sky.CLEAR -> 800
            Sky.MOSTLY_CLEAR -> 801
            Sky.PARTLY_CLOUDY -> 802
            Sky.CLOUDY -> 804
            Sky.FOG -> 741
            Sky.DRIZZLE -> from(300)
            Sky.RAIN -> from(if (c.showers) 520 else 500)
            Sky.FREEZING_RAIN -> 511
            Sky.SNOW -> from(if (c.showers) 620 else 600)
            Sky.THUNDER -> if (c.hail) 202 else 201
        }
    }

    /** Most watches take 273 away again, without the .15. */
    private fun kelvin(celsius: Double) = celsius.roundToInt() + 273
    private fun tenths(x: Double) = Math.round(x * 10) / 10.0

    private fun JsonObjectBuilder.wind(speed: Double, from: Int) {
        put("windSpeed", tenths(speed * 3.6))
        put("windDirection", from)
    }

    private fun JsonObjectBuilder.sunAndMoon(f: Forecast, d: Day, at: LatLon) {
        val date = f.dateOf(d)
        val rises = d.sunrise != 0L && d.sunset != 0L
        // Twice 0 means a night without end, and a whole day of sun one without a night.
        val up = !rises && SunMoon.sunDay(date, at.lat, at.lon, f.zoneId).polar == Polar.ALWAYS_UP
        put("sunRise", if (up) d.time else if (rises) d.sunrise else 0)
        put("sunSet", if (up) d.time + 86400 else if (rises) d.sunset else 0)
        val moon = SunMoon.moonDay(date, at.lat, at.lon, f.zoneId)
        // Once a month it does not rise before midnight. The next time is of more use than none, which is shown as 1970.
        fun time(of: (MoonDay) -> ZonedDateTime?) = (of(moon) ?: of(SunMoon.moonDay(date.plusDays(1), at.lat, at.lon, f.zoneId)))?.toEpochSecond()
        time { it.rise }?.let { put("moonRise", it) }
        time { it.set }?.let { put("moonSet", it) }
        put("moonPhase", (moon.phase * 360).toInt() % 360)
    }

    /** The Plume index at each level, and the amounts of each pollutant in µg/m³ that make it ("Plume AQI: 2023 update", table 3). */
    private val LEVELS = doubleArrayOf(0.0, 20.0, 50.0, 100.0, 150.0, 250.0)
    private val PM25 = doubleArrayOf(0.0, 5.0, 15.0, 30.0, 60.0, 150.0)
    private val PM10 = doubleArrayOf(0.0, 15.0, 45.0, 80.0, 160.0, 400.0)
    private val OZONE = doubleArrayOf(0.0, 50.0, 100.0, 160.0, 240.0, 480.0)
    private val NO2 = doubleArrayOf(0.0, 10.0, 25.0, 200.0, 400.0, 1000.0)

    private fun plume(amount: Double, steps: DoubleArray): Int {
        val i = (1..steps.lastIndex).firstOrNull { amount <= steps[it] } ?: steps.lastIndex
        return (LEVELS[i - 1] + (amount - steps[i - 1]) / (steps[i] - steps[i - 1]) * (LEVELS[i] - LEVELS[i - 1])).roundToInt()
    }

    /** Null when none of what makes up the index is known. */
    private fun air(a: Air): JsonObject? {
        val known = listOf(Triple("pm25", a.pm25, PM25), Triple("pm10", a.pm10, PM10), Triple("o3", a.ozone, OZONE), Triple("no2", a.no2, NO2)).mapNotNull { (name, amount, steps) -> amount?.let { Triple(name, it, plume(it, steps)) } }
        if (known.isEmpty()) return null
        return buildJsonObject {
            put("aqi", known.maxOf { it.third })
            for ((name, amount, index) in known) { put(name, amount); put("${name}Aqi", index) }
            a.so2?.let { put("so2", it) }
            a.co?.let { put("co", it / 1000) }
        }
    }
}

/** An app that passes the weather on to a watch or band. Its [id] is the name of its package. */
data class GadgetApp(val id: String, val name: String)

/** Hands the weather to the apps that were switched on for it. */
class Gadgets(private val context: Context, private val weather: Weather, private val work: CoroutineDispatcher = Dispatchers.Default, private val clock: () -> Instant = Instant::now) {
    private val sending = Mutex()

    /** What went out last, and to whom. */
    private var last: Any? = null

    /** Those on this phone that would take it. */
    fun apps(): List<GadgetApp> {
        val phone = context.packageManager
        val found = phone.queryBroadcastReceivers(Intent(GadgetWeather.ACTION), 0).map { it.activityInfo.applicationInfo }
        return found.distinctBy { it.packageName }.map { GadgetApp(it.packageName, it.loadLabel(phone).toString()) }.sortedBy { it.name }
    }

    /** Sends all places, if anything about them is new or [force]d, and returns whom it went to. */
    suspend fun send(force: Boolean = false): List<GadgetApp> = sending.withLock {
        val state = weather.state.value
        val reports = weather.reports.value
        val to = if (state.prefs.gadgets.isEmpty()) emptyList() else apps().filter { it.id in state.prefs.gadgets }
        val known = state.pages.mapNotNull { p -> reports[p.id]?.let { p to it } }
        val news = to to known.map { (p, r) -> listOf(p, r.forecast?.fetchedAt, r.airAt) }
        if (news == last && !force) return emptyList()
        last = news
        if (to.isEmpty()) return emptyList()
        val sent = withContext(work) {
            val all = known.mapNotNull { (p, r) -> GadgetWeather.json(p, r, clock()) }.ifEmpty { return@withContext null }
            val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(JsonArray(all).toString().encodeToByteArray()) } }.toByteArray()
            // Versions before 0.87 cannot unzip it. They get the first place alone, for all of them could be too much for Android.
            Intent(GadgetWeather.ACTION).putExtra("WeatherGz", zipped).putExtra("WeatherJson", all.first().toString())
        } ?: return emptyList()
        // Without a package Android would not deliver it to an app that is not running.
        for (app in to) context.sendBroadcast(Intent(sent).setPackage(app.id))
        return to
    }
}
