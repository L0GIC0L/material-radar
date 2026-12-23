package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.LatLon
import java.net.URLEncoder
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Forecasts, air quality and place names from open-meteo.com, which needs no key. */
object OpenMeteo {
    private const val CURRENT = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,dew_point_2m,visibility,uv_index"
    private const val HOURLY = "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation_probability,precipitation,snowfall,weather_code,pressure_msl,cloud_cover,visibility,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,is_day,cape"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,sunrise,sunset,uv_index_max,precipitation_sum,snowfall_sum,precipitation_hours,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,sunshine_duration"
    private const val AIR = "us_aqi,european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide"

    /** What the pollen lists are called, and what they are of. */
    private val POLLEN = listOf("alder" to "Alder", "birch" to "Birch", "grass" to "Grass", "mugwort" to "Mugwort", "olive" to "Olive", "ragweed" to "Ragweed")
    val compared = listOf(ForecastModel.ECMWF, ForecastModel.GFS, ForecastModel.ICON, ForecastModel.GEM)

    private fun where(at: LatLon) = at.coarse().let { "latitude=${it.lat}&longitude=${it.lon}&timezone=auto&timeformat=unixtime" }

    /** Sixteen days and yesterday: two full weeks are left whatever the time zone and the hour. */
    fun forecastUrl(at: LatLon, model: ForecastModel) =
        "https://api.open-meteo.com/v1/forecast?${where(at)}&wind_speed_unit=ms&past_days=1&forecast_days=16&forecast_minutely_15=16&minutely_15=precipitation,snowfall&current=$CURRENT&hourly=$HOURLY&daily=$DAILY" +
            if (model == ForecastModel.BEST) "" else "&models=${model.api}"

    fun airUrl(at: LatLon) = "https://air-quality-api.open-meteo.com/v1/air-quality?${where(at)}&forecast_days=5&current=$AIR&hourly=us_aqi,european_aqi," + POLLEN.joinToString(",") { "${it.first}_pollen" }

    fun modelsUrl(at: LatLon) = "https://api.open-meteo.com/v1/forecast?${where(at)}&forecast_days=10&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&models=" + compared.joinToString(",") { it.api }

    fun searchUrl(name: String, language: String) = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name.trim(), "UTF-8")}&count=20&language=$language&format=json"

    fun parseForecast(text: String, fetched: Instant): Forecast {
        val root = StateJson.parseToJsonElement(text).jsonObject
        val offset = root.long("utc_offset_seconds") ?: 0
        val c = root.table("current")
        val now = Now(
            time = c.long("time") ?: fetched.epochSecond, temp = c.number("temperature_2m") ?: throw IllegalArgumentException("no temperature"),
            feels = c.number("apparent_temperature") ?: c.number("temperature_2m")!!, humidity = c.whole("relative_humidity_2m") ?: 0, dew = c.number("dew_point_2m") ?: 0.0,
            code = c.whole("weather_code") ?: 3, day = c.whole("is_day") != 0, rain = c.number("precipitation") ?: 0.0, cloud = c.whole("cloud_cover") ?: 0,
            pressure = c.number("pressure_msl") ?: 1013.0, visibility = c.number("visibility"), wind = c.number("wind_speed_10m") ?: 0.0, gust = c.number("wind_gusts_10m"),
            windFrom = c.whole("wind_direction_10m") ?: 0, uv = c.number("uv_index"),
        )
        val q = root.table("minutely_15")
        val steps = q.times().mapIndexedNotNull { i, t -> q.number("precipitation", i)?.let { Step(t, it, q.number("snowfall", i) ?: 0.0) } }

        val h = root.table("hourly")
        // An hour or a day without a temperature or a weather code is past what the model reaches.
        val hours = h.times().mapIndexedNotNull { i, t ->
            val temp = h.number("temperature_2m", i) ?: return@mapIndexedNotNull null
            Hour(
                time = t, temp = temp, feels = h.number("apparent_temperature", i) ?: temp, humidity = h.whole("relative_humidity_2m", i) ?: 0, dew = h.number("dew_point_2m", i) ?: temp,
                chance = h.whole("precipitation_probability", i), rain = h.number("precipitation", i) ?: 0.0, snow = h.number("snowfall", i) ?: 0.0, code = h.whole("weather_code", i) ?: return@mapIndexedNotNull null,
                pressure = h.number("pressure_msl", i) ?: 1013.0, cloud = h.whole("cloud_cover", i) ?: 0, visibility = h.number("visibility", i), wind = h.number("wind_speed_10m", i) ?: 0.0,
                gust = h.number("wind_gusts_10m", i), windFrom = h.whole("wind_direction_10m", i) ?: 0, uv = h.number("uv_index", i), day = h.whole("is_day", i) != 0, cape = h.number("cape", i),
            )
        }
        val d = root.table("daily")
        val days = d.times().mapIndexedNotNull { i, t ->
            val high = d.number("temperature_2m_max", i) ?: return@mapIndexedNotNull null
            val low = d.number("temperature_2m_min", i) ?: return@mapIndexedNotNull null
            Day(
                time = t, code = d.whole("weather_code", i) ?: return@mapIndexedNotNull null, high = high, low = low, feelsHigh = d.number("apparent_temperature_max", i) ?: high,
                feelsLow = d.number("apparent_temperature_min", i) ?: low, sunrise = d.long("sunrise", i) ?: 0, sunset = d.long("sunset", i) ?: 0, uv = d.number("uv_index_max", i),
                rain = d.number("precipitation_sum", i) ?: 0.0, snow = d.number("snowfall_sum", i) ?: 0.0, rainHours = d.number("precipitation_hours", i) ?: 0.0,
                chance = d.whole("precipitation_probability_max", i), wind = d.number("wind_speed_10m_max", i) ?: 0.0, gust = d.number("wind_gusts_10m_max", i),
                windFrom = d.whole("wind_direction_10m_dominant", i) ?: 0, sunshine = d.number("sunshine_duration", i),
            )
        }
        val zone = root["timezone"]?.jsonPrimitive?.contentOrNull ?: "UTC"
        return Forecast(fetched.epochSecond, if (runCatching { java.time.ZoneId.of(zone) }.isSuccess) zone else java.time.ZoneOffset.ofTotalSeconds(offset.toInt()).id, root.number("elevation") ?: 0.0, now, steps, hours, days)
    }

    fun parseAir(text: String): Air {
        val root = StateJson.parseToJsonElement(text).jsonObject
        val c = root.table("current")
        val h = root.table("hourly")
        val time = c.long("time") ?: 0
        val times = h.times()
        // The most of each kind over the next day, since pollen is worst for a few hours only.
        val from = times.indexOfFirst { it >= time }.coerceAtLeast(0)
        val pollen = POLLEN.mapNotNull { (key, name) -> (from until minOf(from + 24, times.size)).mapNotNull { h.number("${key}_pollen", it) }.maxOrNull()?.let { Pollen(name, it) } }
        return Air(
            time, c.whole("us_aqi"), c.whole("european_aqi"), c.number("pm2_5"), c.number("pm10"), c.number("ozone"), c.number("nitrogen_dioxide"), c.number("sulphur_dioxide"), c.number("carbon_monoxide"),
            times.mapIndexed { i, t -> AirHour(t, h.whole("us_aqi", i), h.whole("european_aqi", i)) }, pollen,
        )
    }

    fun parseModels(text: String): ModelRuns {
        val d = StateJson.parseToJsonElement(text).jsonObject.table("daily")
        val times = d.times()
        return ModelRuns(times, compared.mapNotNull { m ->
            fun list(name: String) = times.indices.map { d.number("${name}_${m.api}", it) }
            ModelRun(m, list("temperature_2m_max"), list("temperature_2m_min"), list("precipitation_sum")).takeIf { run -> run.highs.any { it != null } }
        })
    }

    fun parsePlaces(text: String): List<Place> = (StateJson.parseToJsonElement(text).jsonObject["results"] as? JsonArray).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        fun word(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val lat = o.number("latitude") ?: return@mapNotNull null
        val lon = o.number("longitude") ?: return@mapNotNull null
        Place("om${word("id")}", word("name"), listOf(word("admin1"), word("country")).filter { it.isNotEmpty() && it != word("name") }.joinToString(", "), LatLon(lat, lon), word("country_code"), word("timezone"))
    }

    private fun JsonObject.table(key: String): JsonObject = this[key] as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonObject.times(): List<Long> = (this["time"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull }.orEmpty()
    private fun JsonObject.number(key: String, i: Int? = null): Double? = value(key, i)?.doubleOrNull
    private fun JsonObject.whole(key: String, i: Int? = null): Int? = number(key, i)?.roundToInt()
    private fun JsonObject.long(key: String, i: Int? = null): Long? = value(key, i)?.longOrNull
    private fun JsonObject.value(key: String, i: Int?): JsonPrimitive? = (if (i == null) this[key] else (this[key] as? JsonArray)?.getOrNull(i)) as? JsonPrimitive
}
