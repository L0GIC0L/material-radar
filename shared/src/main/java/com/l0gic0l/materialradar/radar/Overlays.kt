package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.DistanceUnit
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Mercator
import com.l0gic0l.materialradar.core.RainUnit
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.StateJson
import com.l0gic0l.materialradar.data.Web
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** How things on the map are put into words: the reader's units and clock. */
data class Wording(val units: Units, val zone: ZoneId, val now: Instant) {
    fun time(t: Instant): String = units.time(t.atZone(zone))

    /** The time alone if it is within a day, else the date. */
    fun until(t: Instant): String = "Until " + if (t.epochSecond - now.epochSecond < 20 * 3600) time(t) else DAY.format(t.atZone(zone))

    fun day(t: Instant): String = DATE.format(t.atZone(zone))

    /** Heights and depths are said the way pilots and maps do where miles are used. */
    fun height(feet: Double): String = if (units.distance == DistanceUnit.MILES) "%,d ft".format(Locale.US, feet.roundToInt()) else "%.1f km".format(Locale.US, feet * 0.3048 / 1000)
    fun depth(km: Double): String = if (units.distance == DistanceUnit.MILES) "%.1f mi".format(Locale.US, km / 1.609344) else "${km.roundToInt()} km"

    /** The size of a hailstone. */
    fun hail(inches: Double): String = if (units.rain == RainUnit.INCH) "${number(inches)} in" else "${(inches * 25.4).roundToInt()} mm"
    fun number(x: Double): String = if (x == Math.rint(x)) "%,d".format(Locale.US, x.toLong()) else "%.2f".format(Locale.US, x).trimEnd('0')

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
    }
}

/** A storm the radars keep track of. [heading] is where it goes, in degrees; [speed] is in m/s, [top] in thousands of feet and [hail] in inches. */
data class Cell(val at: LatLon, val radar: String, val id: String, val heading: Double, val speed: Double, val dbz: Int, val top: Double, val hail: Double, val rotation: Int, val tornado: Boolean, val time: Long) {
    fun after(seconds: Double) = at.travel(heading, speed * seconds)

    /** When it gets to a place if it goes on as it does, or null if it misses it. A storm is some miles wide, and the further away the less sure. */
    fun arrival(place: LatLon): Instant? {
        if (speed < 2) return null
        val distance = at.distanceTo(place)
        val off = Math.toRadians(at.bearingTo(place) - heading)
        val along = distance * cos(off)
        val seconds = along / speed
        return if (along > 0 && seconds <= 5400 && abs(distance * sin(off)) <= maxOf(8000.0, distance * 0.12)) Instant.ofEpochSecond(time + seconds.toLong()) else null
    }
}

/** An overlay as far as it could be loaded. If it is not [whole], something that goes along with it is missing or older than it should be. */
class Loaded(val marks: List<Mark>, val whole: Boolean)

/** Reads what the services say about storms, fronts, quakes and so on, and turns it into marks for the map. */
object Overlays {
    /** Seconds after which it is worth asking again. */
    fun period(overlay: Overlay): Long = when (overlay) {
        Overlay.WARNINGS -> 60
        Overlay.CELLS -> 120
        Overlay.REPORTS, Overlay.QUAKES, Overlay.NIGHT -> 300
        Overlay.STATIONS, Overlay.AVIATION -> 600
        Overlay.OUTLOOK, Overlay.TROPICAL -> 1800
        else -> 3600
    }

    /** Which ones change with what the map shows. */
    fun local(overlay: Overlay) = overlay == Overlay.STATIONS || overlay == Overlay.WIND

    /** Below this zoom there would be too many. */
    const val STATIONS_FROM = 4.5

    /**
     * The marks of one overlay. [past] is the time looked back at, for which only some have anything. [said] is what came the last
     * times with things that only go along with an overlay: while their services are silent, it holds for an hour.
     */
    suspend fun load(
        web: Web, overlay: Overlay, view: Viewport, words: Wording, past: Instant?, home: Pair<String, LatLon>?,
        said: MutableMap<String, Pair<Instant, String>> = ConcurrentHashMap(),
    ): Loaded = coroutineScope {
        // Reports still come in for a day or two. After that nothing changes any more.
        val age = if (past != null && past < words.now.minusSeconds(2 * 86_400)) RadarSource.KEEP else period(overlay).toInt() - 5
        var whole = true
        suspend fun ask(url: String) = web.text(url, age)

        // Something that only goes along with the overlay, if it comes within [limit] ms. It must not throw: that would take the
        // others in this scope down with it, no matter who catches it where it is waited for.
        fun aside(url: String, limit: Long = Long.MAX_VALUE, read: (String) -> List<Mark>) = async {
            val text = withTimeoutOrNull(limit) { orNull { ask(url) } }
            if (text == null) whole = false else said[url] = words.now to text
            (text ?: said[url]?.takeIf { it.first > words.now.minusSeconds(3600) }?.second)?.let { orNull { read(it) } }.orEmpty()
        }
        val marks = when (overlay) {
            Overlay.WARNINGS -> {
                // Looking back, the service is asked for what was in force then, by each door in its own way.
                val then = if (past == null) words else words.copy(now = past)
                val warnings = warnings(ask("$IEM/geojson/sbw.geojson" + past?.let { "?ts=$it" }.orEmpty()), then)
                // A new connection can take this service seconds, so the watches come over the same one, and may not hold up the warnings for long.
                aside("$IEM/json/spcwatch.py" + past?.let { "?ts=" + TWELVE_DIGITS.format(it.atOffset(ZoneOffset.UTC)) }.orEmpty(), limit = 3_000) { watches(it, then) }.await() + warnings
            }
            Overlay.REPORTS ->
                if (past == null) reports(ask("$IEM/geojson/lsr.php?hours=24"), words)
                else reports(ask("$IEM/geojson/lsr.geojson?sts=${past.minusSeconds(3600)}&ets=${past.plusSeconds(3 * 3600)}"), words)
            Overlay.SITES -> Sites.all.map { Mark(Shape.POINT, listOf(listOf(it.at)), 0xFF4FC3F7.toInt(), it.name, "Radar station ${it.id}", label = it.id, icon = Sign.RADAR) }
            else -> if (past != null) emptyList() else when (overlay) {
                Overlay.CELLS -> cells(ask("$IEM/geojson/nexrad_attr.geojson")).filter { words.now.epochSecond - it.time < 1800 && it.dbz >= 40 }.flatMap { storm(it, home, words) }
                Overlay.OUTLOOK -> outlook(ask("https://www.spc.noaa.gov/products/outlook/day1otlk_cat.nolyr.geojson"), words)
                Overlay.FRONTS -> fronts(ask("https://www.wpc.ncep.noaa.gov/discussions/codsus_hr"), words)
                Overlay.QUAKES -> quakes(ask("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson"), words)
                Overlay.FIRES -> fires(ask("$FIRES/query?where=IncidentTypeCategory%3D%27WF%27&outFields=IncidentName,IncidentSize,PercentContained,POOState,IncidentTypeCategory,FireDiscoveryDateTime&f=geojson"), words)
                Overlay.AVIATION -> {
                    val airmets = aside("https://aviationweather.gov/api/data/gairmet?format=geojson") { airmets(it, words) }
                    sigmets(ask("https://aviationweather.gov/api/data/airsigmet?format=geojson"), words).let { airmets.await() + it }
                }
                Overlay.STATIONS -> if (view.zoom < STATIONS_FROM) emptyList() else {
                    val w = MapWindow.around(view, 0..22, 256)
                    stations(ask("https://aviationweather.gov/api/data/metar?bbox=${tenth(w.south)},${tenth(w.west)},${tenth(w.north)},${tenth(w.east)}&format=json"), words)
                }
                Overlay.TROPICAL -> {
                    fun layer(id: Int, read: (String) -> List<Mark>) = aside("$NHC/$id/query?where=1%3D1&outFields=*&f=geojson", read = read)
                    val areas = layer(3, ::breeding)
                    val storms = storms(ask("https://www.nhc.noaa.gov/CurrentStorms.json"), words)
                    val parts = if (storms.isEmpty()) emptyList() else listOf(layer(7, ::cone), layer(6, ::track), layer(8, ::coast), layer(5) { trackPoints(it, words) })
                    (listOf(areas) + parts).awaitAll().flatten() + storms
                }
                Overlay.NIGHT -> night(words.now)
                else -> emptyList()
            }
        }
        Loaded(marks, whole)
    }

    // ---- Warnings ----------------------------------------------------------------------------------------

    private class Warning(val color: Long, val rank: Int)

    private val WARNINGS = mapOf(
        "TO" to Warning(0xFFFF2D2D, 90), "EW" to Warning(0xFFFF6D00, 85), "SV" to Warning(0xFFFFB020, 70), "SQ" to Warning(0xFFC77DFF, 65), "FF" to Warning(0xFF35D04F, 60),
        "DS" to Warning(0xFFC9A26B, 55), "MA" to Warning(0xFF40C4FF, 50), "FL" to Warning(0xFF2E9E55, 30), "FA" to Warning(0xFF2E9E55, 30),
    )

    fun warnings(text: String, words: Wording): List<Mark> = features(text).flatMap { f ->
        val end = f.time("expire_utc") ?: f.time("polygon_end")
        if (end != null && end <= words.now) return@flatMap emptyList()
        val worst = f.word("is_emergency") == "true"
        val kind = WARNINGS[f.word("phenomena")] ?: Warning(0xFFB0BEC5, 20)
        val name = f.word("ps").let { if (worst) it.replace("Warning", "Emergency") else it }
        val says = listOfNotNull(
            end?.let(words::until),
            if (f.word("is_pds") == "true") "Particularly dangerous situation" else null,
            f.number("hailtag")?.takeIf { it > 0 }?.let { "Hail up to ${words.hail(it)}" },
            f.number("windtag")?.takeIf { it > 0 }?.let { "Gusts up to ${words.units.speed(if (f.word("phenomena") == "MA") it * KNOT else it * MPH)}" },
            f.word("tornadotag").takeIf { it.isNotEmpty() }?.let { "Tornado: ${it.lowercase()}" },
            f.word("damagetag").takeIf { it.isNotEmpty() }?.let { "Damage: ${it.lowercase()}" },
        )
        f.areas().map { Mark(Shape.AREA, it, (if (worst) 0xFFFF00C8 else kind.color).toInt(), name, says.joinToString("\n"), size = if (kind.rank >= 70) 3f else 2f, fill = if (worst) 0.3f else 0.14f, rank = if (worst) 95 else kind.rank, more = f.word("product_id").takeIf { id -> id.isNotEmpty() }?.let { id -> "$IEM/api/1/nwstext/$id" }) }
    }.sortedBy { it.rank }

    fun watches(text: String, words: Wording): List<Mark> = features(text).flatMap { f ->
        val end = f.time("expire")
        if (end != null && end <= words.now) return@flatMap emptyList()
        val tornado = f.word("type") == "TOR"
        val says = listOfNotNull(end?.let(words::until), f.number("max_hail_size")?.takeIf { it > 0 }?.let { "Hail up to ${words.hail(it)}" }, f.number("max_wind_gust_knots")?.takeIf { it > 0 }?.let { "Gusts up to ${words.units.speed(it * KNOT)}" })
        f.areas().map { Mark(Shape.AREA, it, if (tornado) 0xFFFFEB3B.toInt() else 0xFFDB7093.toInt(), "${if (tornado) "Tornado" else "Severe Thunderstorm"} Watch ${f.word("number")}", says.joinToString("\n"), fill = 0.06f, dashed = true, rank = 10) }
    }

    // ---- Storms ------------------------------------------------------------------------------------------

    fun cells(text: String): List<Cell> = features(text).mapNotNull { f ->
        Cell(
            at = f.point() ?: return@mapNotNull null, radar = f.word("nexrad"), id = f.word("storm_id"),
            // As with wind, the number says where it comes from.
            heading = ((f.number("drct") ?: 0.0) + 180).mod(360.0), speed = (f.number("sknt") ?: 0.0) * KNOT,
            dbz = f.number("max_dbz")?.toInt() ?: 0, top = f.number("top") ?: 0.0, hail = f.number("max_size") ?: 0.0,
            rotation = f.word("meso").toIntOrNull() ?: 0, tornado = f.word("tvs").let { it.isNotEmpty() && it != "NONE" }, time = f.time("valid")?.epochSecond ?: return@mapNotNull null,
        )
    }

    /** A storm, where it will be in the next hour, and a dot for every quarter of it. */
    fun storm(c: Cell, home: Pair<String, LatLon>?, words: Wording): List<Mark> {
        val turning = c.tornado || c.rotation >= 5
        val color = when { turning -> 0xFFFF5252; c.hail >= 0.5 -> 0xFFFFD740; else -> 0xFFFFFFFF }.toInt()
        val title = when { turning -> "Storm with rotation"; c.hail >= 0.5 -> "Storm with hail"; else -> "Storm" }
        val moves = c.speed >= 2
        val says = listOfNotNull(
            if (moves) "Moving ${compass(c.heading)} at ${words.units.speed(c.speed)}" else "Hardly moving",
            "Echo ${c.dbz} dBZ, top ${words.height(c.top * 1000)}",
            if (c.hail > 0) "Hail up to ${words.hail(c.hail)}" else null,
            home?.let { (name, at) -> c.arrival(at)?.let { t -> "Could reach $name around ${words.time(Instant.ofEpochSecond((t.epochSecond + 150) / 300 * 300))}" } },
        ).joinToString("\n")
        val rank = c.dbz + (if (c.tornado) 100 else 0) + (if (c.hail >= 0.5) 20 else 0)
        val point = Mark(Shape.POINT, listOf(listOf(c.at)), color, title, says, icon = when { c.tornado -> Sign.TORNADO; turning -> Sign.ROTATION; c.hail >= 0.5 -> Sign.HAIL; else -> Sign.STORM }, rank = rank)
        if (!moves) return listOf(point)
        val path = (0..4).map { c.after(it * 900.0) }
        return listOf(point, Mark(Shape.LINE, listOf(path), color, title, says, rank = rank)) + path.drop(1).map { Mark(Shape.POINT, listOf(listOf(it)), color, title, says, size = 3f, rank = rank) }
    }

    private class Kind(val part: String, val sign: Sign, val name: String? = null)

    /** Reports are told apart by the first of these parts their type contains. */
    private val REPORTS = listOf(
        Kind("TORNADO", Sign.TORNADO, "Tornado"), Kind("FUNNEL", Sign.ROTATION, "Funnel cloud"), Kind("WATER SPOUT", Sign.ROTATION, "Waterspout"), Kind("WATERSPOUT", Sign.ROTATION, "Waterspout"),
        Kind("HAIL", Sign.HAIL, "Hail"), Kind("NON-TSTM WND GST", Sign.WIND, "Wind gust"), Kind("NON-TSTM WND DMG", Sign.WIND, "Wind damage"), Kind("TSTM WND DMG", Sign.WIND, "Thunderstorm wind damage"),
        Kind("TSTM WND GST", Sign.WIND, "Thunderstorm gust"), Kind("TSTM WIND", Sign.WIND, "Thunderstorm gust"), Kind("HIGH SUST WINDS", Sign.WIND, "Strong wind"), Kind("DOWNBURST", Sign.WIND), Kind("WIND CHILL", Sign.OTHER),
        Kind("FREEZING", Sign.ICE), Kind("ICE", Sign.ICE), Kind("SLEET", Sign.ICE), Kind("SNOW", Sign.SNOW), Kind("BLIZZARD", Sign.SNOW), Kind("FLOOD", Sign.FLOOD), Kind("SURGE", Sign.FLOOD), Kind("TIDE", Sign.FLOOD),
        Kind("DEBRIS", Sign.FLOOD), Kind("LIGHTNING", Sign.LIGHTNING), Kind("RAIN", Sign.RAIN), Kind("FIRE", Sign.FIRE),
    )

    private val SIGN_COLORS = mapOf(
        Sign.TORNADO to 0xFFFF5252, Sign.ROTATION to 0xFFFF8A80, Sign.HAIL to 0xFF69F0AE, Sign.WIND to 0xFF40C4FF, Sign.SNOW to 0xFFE1F5FE, Sign.ICE to 0xFFEA80FC, Sign.RAIN to 0xFF64B5F6,
        Sign.FLOOD to 0xFF4DB6AC, Sign.LIGHTNING to 0xFFFFD740, Sign.FIRE to 0xFFFF9100, Sign.OTHER to 0xFFCFD8DC,
    )

    fun reports(text: String, words: Wording): List<Mark> = features(text).mapNotNull { f ->
        val type = f.word("typetext").uppercase()
        val kind = REPORTS.firstOrNull { it.part in type }
        val sign = kind?.sign ?: Sign.OTHER
        val size = f.number("magf")?.takeIf { it > 0 }?.let { m ->
            when (f.word("unit").lowercase()) {
                "mph" -> words.units.speed(m * MPH)
                "kts" -> words.units.speed(m * KNOT)
                "inch" -> when (sign) { Sign.HAIL -> words.hail(m); Sign.SNOW -> words.units.snow(m * 2.54); else -> words.units.rain(m * 25.4) }
                "foot" -> words.height(m)
                "mile" -> "sight ${words.units.distance(m * 1609.344)}"
                "f" -> words.units.temp((m - 32) / 1.8)
                else -> null
            }
        }
        val remark = f.word("remark").replace("&&", "").trim().takeIf { it.isNotEmpty() && "Site ID" !in it }
        val says = listOfNotNull(
            "${f.word("city")}, ${f.word("state")}",
            f.time("valid")?.let { t -> listOf(words.time(t), f.word("source").let { if (it.uppercase() == it || " " in it) sentence(it).replaceFirstChar(Char::lowercase) else it }).filter { it.isNotEmpty() }.joinToString(", ") },
            remark,
        )
        Mark(Shape.POINT, listOf(listOf(f.point() ?: return@mapNotNull null)), SIGN_COLORS.getValue(sign).toInt(), listOfNotNull(kind?.name ?: sentence(type), size).joinToString(", "), says.joinToString("\n"), icon = sign, rank = 40 - sign.ordinal)
    }

    private class Risk(val name: String, val says: String, val rank: Int)

    private val RISKS = mapOf(
        "TSTM" to Risk("General thunderstorms", "No severe storms expected", 0), "MRGL" to Risk("Marginal risk (1 of 5)", "Isolated severe storms possible", 1), "SLGT" to Risk("Slight risk (2 of 5)", "Scattered severe storms possible", 2),
        "ENH" to Risk("Enhanced risk (3 of 5)", "Numerous severe storms possible", 3), "MDT" to Risk("Moderate risk (4 of 5)", "Widespread severe storms likely", 4), "HIGH" to Risk("High risk (5 of 5)", "Widespread severe storms expected", 5),
    )

    fun outlook(text: String, words: Wording): List<Mark> = features(text).flatMap { f ->
        val risk = RISKS[f.word("LABEL")] ?: return@flatMap emptyList()
        val color = f.word("fill").removePrefix("#").toIntOrNull(16)?.or(0xFF shl 24) ?: return@flatMap emptyList()
        f.areas().map { Mark(Shape.AREA, it, color, risk.name, listOfNotNull(risk.says, f.time("EXPIRE_ISO")?.let(words::until)).joinToString("\n"), fill = 0.22f, rank = risk.rank) }
    }.sortedBy { it.rank }

    // ---- Fronts ------------------------------------------------------------------------------------------

    private class Front(val name: String, val color: Long, val icon: Sign?)

    private val FRONTS = mapOf(
        "COLD" to Front("Cold front", 0xFF448AFF, Sign.COLD), "WARM" to Front("Warm front", 0xFFFF5252, Sign.WARM), "OCFNT" to Front("Occluded front", 0xFFBB6BFF, Sign.OCCLUDED),
        "STNRY" to Front("Stationary front", 0xFF448AFF, Sign.STATIONARY), "TROF" to Front("Trough", 0xFFFF9E40, null),
    )

    /** The bulletin of the Weather Prediction Center: for each kind of line its corners, as latitude and longitude west in tenths of a degree. */
    fun fronts(text: String, words: Wording): List<Mark> {
        val from = text.indexOf("VALID").takeIf { it >= 0 } ?: return emptyList()
        val tokens = text.substring(from).split(Regex("\\s+"))
        // MMDDHHZ, of this year or of the one that just ended.
        val valid = tokens[1].takeIf { Regex("\\d{6}Z").matches(it) }?.let { s ->
            val year = words.now.atZone(ZoneId.of("UTC")).year
            listOf(year, year - 1, year + 1).mapNotNull { y -> runCatching { ZonedDateTime.of(y, s.substring(0, 2).toInt(), s.substring(2, 4).toInt(), s.substring(4, 6).toInt(), 0, 0, 0, ZoneId.of("UTC")).toInstant() }.getOrNull() }.minByOrNull { abs(it.epochSecond - words.now.epochSecond) }
        }
        val at = valid?.let { " at ${words.units.hour(it.atZone(words.zone))}" }.orEmpty()
        val marks = mutableListOf<Mark>()
        val numbers = mutableListOf<String>()
        var kind = ""
        fun place(code: String): LatLon = code.dropLast(4).let { LatLon(if (it.length > 2) it.toInt() / 10.0 else it.toDouble(), -code.takeLast(4).toInt() / 10.0) }
        fun finish() {
            if (kind == "HIGHS" || kind == "LOWS") for ((pressure, code) in numbers.chunked(2).filter { it.size == 2 }) {
                val high = kind == "HIGHS"
                marks += Mark(Shape.POINT, listOf(listOf(place(code))), if (high) 0xFF448AFF.toInt() else 0xFFFF5252.toInt(), if (high) "High pressure" else "Low pressure", words.units.pressure(pressure.toDouble()) + at, label = "${kind[0]}\n$pressure", icon = Sign.WORDS, size = 17f, rank = 100)
            }
            FRONTS[kind]?.let { f ->
                val corners = numbers.map(::place).distinct()
                if (corners.size > 1) marks += Mark(Shape.LINE, listOf(smooth(corners)), f.color.toInt(), f.name, "Surface analysis$at", icon = f.icon, size = if (f.icon == null) 2f else 3f, dashed = f.icon == null)
            }
            numbers.clear()
        }
        for (t in tokens.drop(2)) when {
            t == "$$" || t == "VALID" -> break
            t in FRONTS || t == "HIGHS" || t == "LOWS" -> { finish(); kind = t }
            t.length in 3..8 && t.all(Char::isDigit) -> numbers += t
        }
        finish()
        return marks
    }

    /** A curve through all the points (Catmull-Rom), as fronts are drawn by hand. */
    private fun smooth(p: List<LatLon>): List<LatLon> = p.indices.drop(1).flatMap { i ->
        val a = p[maxOf(i - 2, 0)]
        val b = p[i - 1]
        val c = p[i]
        val d = p[minOf(i + 1, p.lastIndex)]
        fun at(t: Double, a: Double, b: Double, c: Double, d: Double) = (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t) / 2
        (0 until CURVE).map { k -> (k.toDouble() / CURVE).let { t -> if (k == 0) b else LatLon(at(t, a.lat, b.lat, c.lat, d.lat), at(t, a.lon, b.lon, c.lon, d.lon)) } }
    } + p.last()

    // ---- Hurricanes --------------------------------------------------------------------------------------

    private val CLASSES = mapOf("HU" to "Hurricane", "TS" to "Tropical Storm", "TD" to "Tropical Depression", "STS" to "Subtropical Storm", "STD" to "Subtropical Depression", "PTC" to "Post-Tropical Cyclone", "TY" to "Typhoon", "STY" to "Super Typhoon")

    /** Of the Saffir-Simpson scale, from the wind in knots; null below a hurricane. */
    fun category(knots: Int): String? = when { knots >= 137 -> 5; knots >= 113 -> 4; knots >= 96 -> 3; knots >= 83 -> 2; knots >= 64 -> 1; else -> null }?.let { "Category $it" }

    private fun strength(knots: Int): Int = when { knots >= 113 -> 0xFFFF1744; knots >= 96 -> 0xFFFF6E40; knots >= 64 -> 0xFFFFAB40; knots >= 34 -> 0xFFFFEE58; else -> 0xFF80D8FF }.toInt()

    fun storms(text: String, words: Wording): List<Mark> = (StateJson.parseToJsonElement(text).jsonObject["activeStorms"] as? JsonArray).orEmpty().map { Feature(it.jsonObject, null) }.mapNotNull { s ->
        val at = LatLon(s.number("latitudeNumeric") ?: return@mapNotNull null, s.number("longitudeNumeric") ?: return@mapNotNull null)
        val knots = s.number("intensity")?.toInt() ?: 0
        val says = listOfNotNull(
            category(knots), "${words.units.speed(knots * KNOT)} winds", s.number("pressure")?.let { "Pressure ${words.units.pressure(it)}" },
            s.number("movementSpeed")?.takeIf { it > 0 }?.let { "Moving ${compass(s.number("movementDir") ?: 0.0)} at ${words.units.speed(it * MPH)}" }, s.time("lastUpdate")?.let { "As of ${words.time(it)}" },
        )
        Mark(Shape.POINT, listOf(listOf(at)), strength(knots), "${CLASSES[s.word("classification")] ?: "Storm"} ${s.word("name")}", says.joinToString("\n"), label = s.word("name"), icon = if (knots >= 64) Sign.HURRICANE else Sign.TROPICAL, rank = 1000)
    }

    fun cone(text: String): List<Mark> = features(text).flatMap { f -> f.areas().map { Mark(Shape.AREA, it, 0xFFFFFFFF.toInt(), "Where ${f.word("stormname")} may go", "The middle of the storm stays within this area two times out of three. Its wind and rain reach further.", fill = 0.18f) } }
    fun track(text: String): List<Mark> = features(text).flatMap { f -> f.lines().map { Mark(Shape.LINE, listOf(it), 0xFFFFFFFF.toInt(), "Track of ${f.word("stormname")}") } }

    private val COASTS = mapOf("HWR" to (0xFFFF1744 to "Hurricane warning"), "HWA" to (0xFFFF80AB to "Hurricane watch"), "TWR" to (0xFF448AFF to "Tropical storm warning"), "TWA" to (0xFFFFEE58 to "Tropical storm watch"))

    fun coast(text: String): List<Mark> = features(text).flatMap { f -> COASTS[f.word("tcww")]?.let { (color, name) -> f.lines().map { Mark(Shape.LINE, listOf(it), color.toInt(), name, "For ${f.word("stormname")}", size = 4f, rank = 5) } }.orEmpty() }

    fun trackPoints(text: String, words: Wording): List<Mark> = features(text).mapNotNull { f ->
        val knots = f.number("maxwind")?.toInt() ?: 0
        val says = listOf(category(knots) ?: f.word("tcdvlp"), "${words.units.speed(knots * KNOT)} winds" + (f.number("gust")?.takeIf { it > knots }?.let { ", gusts ${words.units.speed(it * KNOT)}" }.orEmpty()))
        Mark(Shape.POINT, listOf(listOf(f.point() ?: return@mapNotNull null)), strength(knots), "${f.word("stormname")}, ${f.word("datelbl")}", says.joinToString("\n"), label = f.word("datelbl"), size = 6f, rank = 500)
    }

    /** Where a storm may form. */
    fun breeding(text: String): List<Mark> = features(text).flatMap { f ->
        val chance = f.word("prob7day")
        val color = when (f.word("risk7day").lowercase()) { "high" -> 0xFFFF5252; "medium" -> 0xFFFFAB40; else -> 0xFFFFEE58 }.toInt()
        f.areas().map { Mark(Shape.AREA, it, color, "$chance chance of a tropical storm", "Within 7 days; ${f.word("prob2day")} within 2 days", fill = 0.2f) }
    }

    // ---- Ground and air ----------------------------------------------------------------------------------

    fun quakes(text: String, words: Wording): List<Mark> = features(text).mapNotNull { f ->
        val size = f.number("mag") ?: return@mapNotNull null
        val t = f.number("time")?.let { Instant.ofEpochMilli(it.toLong()) }
        val color = if (t != null && words.now.epochSecond - t.epochSecond < 3600) 0xFFFF5252 else 0xFFFFA726
        val says = listOf(f.word("place"), listOfNotNull(t?.let(words::time), f.depth()?.let { "${words.depth(it)} deep" }).joinToString(", "))
        Mark(Shape.POINT, listOf(listOf(f.point() ?: return@mapNotNull null)), color.toInt(), "Magnitude ${"%.1f".format(Locale.US, size)}", says.joinToString("\n"), label = if (size >= 4) "%.1f".format(Locale.US, size) else "", size = (2 + size * 2).toFloat(), rank = (size * 10).toInt())
    }

    fun fires(text: String, words: Wording): List<Mark> = features(text).mapNotNull { f ->
        // Woods are also burned on purpose, which is listed too.
        if (f.word("IncidentTypeCategory") != "WF") return@mapNotNull null
        val acres = f.number("IncidentSize")?.takeIf { it > 0 }
        val size = acres?.let { if (words.units.distance == DistanceUnit.MILES) "%,d acre%s".format(Locale.US, it.roundToInt(), if (it.roundToInt() == 1) "" else "s") else "%,d ha".format(Locale.US, (it * 0.40469).roundToInt().coerceAtLeast(1)) }
        val says = listOfNotNull(listOfNotNull(size, f.number("PercentContained")?.let { "${it.roundToInt()}% contained" }).joinToString(", ").takeIf { it.isNotEmpty() }, f.number("FireDiscoveryDateTime")?.let { "Since ${words.day(Instant.ofEpochMilli(it.toLong()))}" })
        val name = f.word("IncidentName").trim().lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) }
        Mark(Shape.POINT, listOf(listOf(f.point() ?: return@mapNotNull null)), 0xFFFF7043.toInt(), "$name fire", says.joinToString("\n"), icon = Sign.FIRE, rank = acres?.let { Math.log10(it + 1) * 100 }?.toInt() ?: 0)
    }

    private val HAZARDS = mapOf(
        "CONVECTIVE" to "thunderstorms", "TS" to "thunderstorms", "TURB" to "turbulence", "TURB-LO" to "turbulence", "TURB-HI" to "turbulence", "ICE" to "ice", "ICING" to "ice", "IFR" to "low clouds or fog",
        "DS" to "dust", "SS" to "sand", "VA" to "volcanic ash", "TC" to "tropical cyclone", "MT_OBSC" to "mountains in clouds", "LLWS" to "wind shear near the ground", "SFC_WND" to "strong wind on the ground",
    )
    private val HAZARD_COLORS = mapOf("thunderstorms" to 0xFFFF5252, "turbulence" to 0xFFFFA726, "ice" to 0xFF40C4FF, "low clouds or fog" to 0xFFBA68C8, "dust" to 0xFFD7A86E, "volcanic ash" to 0xFF8D6E63)

    private fun hazard(kind: String, code: String, says: List<String>, areas: List<List<List<LatLon>>>, strong: Boolean): List<Mark> {
        val name = HAZARDS[code] ?: code.lowercase()
        return areas.map { Mark(Shape.AREA, it, (HAZARD_COLORS[name] ?: 0xFFB0BEC5).toInt(), "$kind: $name", says.joinToString("\n"), size = if (strong) 2f else 1.5f, fill = if (strong) 0.14f else 0.05f, dashed = !strong, rank = if (strong) 1 else 0) }
    }

    fun sigmets(text: String, words: Wording): List<Mark> = features(text).flatMap { f ->
        val top = (f.number("altitudeHi2") ?: f.number("altitudeHi1"))?.takeIf { it > 0 }
        val says = listOfNotNull(f.time("validTimeTo")?.let(words::until), top?.let { "Up to ${words.height(it * 100)}" }, Nws.reflow(f.word("rawAirSigmet")).takeIf { it.isNotEmpty() })
        hazard("SIGMET", f.word("hazard"), says, f.areas(), strong = true)
    }

    fun airmets(text: String, words: Wording): List<Mark> = features(text).filter { "FZLVL" !in it.word("hazard") }.flatMap { f ->
        val base = f.word("base").toIntOrNull()
        val top = f.word("top").toIntOrNull()
        val level = when { top == null -> null; base == null -> "Up to ${words.height(top * 100.0)}"; else -> "%,d to ".format(Locale.US, base * 100).takeIf { words.units.distance == DistanceUnit.MILES }.let { (it ?: "${words.height(base * 100.0)} to ") + words.height(top * 100.0) } }
        hazard("AIRMET", f.word("hazard"), listOfNotNull(level, f.word("dueTo").takeIf { it.isNotEmpty() }), f.areas(), strong = false)
    }

    /** From cold to hot, in °C. */
    private val HEAT = listOf(-30 to 0xFFB39DDB, -18 to 0xFF9FA8DA, -7 to 0xFF82B1FF, 0 to 0xFF80D8FF, 7 to 0xFF84FFFF, 13 to 0xFFA7FFEB, 18 to 0xFFB9F6CA, 24 to 0xFFFFF59D, 29 to 0xFFFFD180, 35 to 0xFFFF9E80, 99 to 0xFFFF8A80)

    fun stations(text: String, words: Wording): List<Mark> = StateJson.parseToJsonElement(text).jsonArray.map { Feature(it.jsonObject, null) }.mapNotNull { s ->
        val temp = s.number("temp") ?: return@mapNotNull null
        val at = LatLon(s.number("lat") ?: return@mapNotNull null, s.number("lon") ?: return@mapNotNull null)
        val knots = s.number("wspd")
        val sight = s.word("visib").let { v -> v.trimEnd('+').toDoubleOrNull()?.let { (if (v.endsWith('+')) "over " else "") + words.units.distance(it * 1609.344) } }
        val says = listOfNotNull(
            s.number("dewp")?.let { "Dew point ${words.units.temp(it)}" },
            knots?.let { k -> if (k < 1) "Calm" else "Wind ${s.number("wdir")?.let { compass(it) + " " }.orEmpty()}${words.units.speed(k * KNOT)}" + s.number("wgst")?.let { ", gusts ${words.units.speed(it * KNOT)}" }.orEmpty() },
            sight?.let { "Visibility $it" }, s.number("altim")?.let { "Pressure ${words.units.pressure(it)}" }, s.number("obsTime")?.let { words.time(Instant.ofEpochSecond(it.toLong())) },
        )
        val name = s.word("name").split(", ").first()
        Mark(Shape.POINT, listOf(listOf(at)), HEAT.first { temp <= it.first }.second.toInt(), name, says.joinToString("\n"), label = words.units.temp(temp), icon = Sign.PILL, size = 13f, rank = if (s.word("rawOb").contains("AUTO")) 0 else 10)
    }

    /** The half of the world, more or less, where the sun is below the horizon. */
    fun night(t: Instant): List<Mark> {
        val sun = SunMoon.overhead(t)
        val slope = tan(Math.toRadians(sun.lat)).let { if (abs(it) < 1e-6) 1e-6 else it }
        val edge = (-180..180 step 2).map { lon -> LatLon(Math.toDegrees(atan(-cos(Math.toRadians(lon - sun.lon)) / slope)).coerceIn(-Mercator.MAX_LAT, Mercator.MAX_LAT), lon.toDouble()) }
        // In northern winter the dark part has the north pole in it, in summer the south pole.
        val pole = if (sun.lat < 0) Mercator.MAX_LAT else -Mercator.MAX_LAT
        return listOf(Mark(Shape.AREA, listOf(edge + LatLon(pole, 180.0) + LatLon(pole, -180.0)), 0xFF000022.toInt(), "Night", size = 0f, fill = 0.35f))
    }

    // ---- Reading -----------------------------------------------------------------------------------------

    private class Feature(private val properties: JsonObject, private val geometry: JsonObject?) {
        fun word(key: String): String = (properties[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        fun number(key: String): Double? = (properties[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }
        fun time(key: String): Instant? = runCatching { OffsetDateTime.parse(word(key)).toInstant() }.getOrNull()

        private val type = (geometry?.get("type") as? JsonPrimitive)?.contentOrNull
        private val coordinates get() = geometry?.get("coordinates") as? JsonArray
        private fun JsonArray.place() = LatLon((get(1) as JsonPrimitive).doubleOrNull ?: 0.0, (get(0) as JsonPrimitive).doubleOrNull ?: 0.0)
        private fun JsonArray.places() = map { it.jsonArray.place() }

        fun point(): LatLon? = if (type == "Point") coordinates?.place() else null
        fun depth(): Double? = (coordinates?.getOrNull(2) as? JsonPrimitive)?.doubleOrNull
        fun lines(): List<List<LatLon>> = when (type) { "LineString" -> listOf(coordinates!!.places()); "MultiLineString" -> coordinates!!.map { it.jsonArray.places() }; else -> emptyList() }

        /** The polygons, each as its outline and its holes. */
        fun areas(): List<List<List<LatLon>>> = when (type) { "Polygon" -> listOf(coordinates!!); "MultiPolygon" -> coordinates!!.map { it.jsonArray }; else -> emptyList() }.map { p -> p.map { it.jsonArray.places() } }
    }

    private fun features(text: String): List<Feature> = (StateJson.parseToJsonElement(text).jsonObject["features"] as? JsonArray).orEmpty().map { it.jsonObject }.mapNotNull { f -> (f["properties"] as? JsonObject)?.let { Feature(it, f["geometry"] as? JsonObject) } }

    private fun sentence(shouted: String) = shouted.lowercase().replaceFirstChar(Char::uppercase)
    private fun tenth(x: Double) = "%.1f".format(Locale.US, x)

    private val TWELVE_DIGITS = DateTimeFormatter.ofPattern("yyyyMMddHHmm", Locale.US)

    private const val IEM = "https://mesonet.agron.iastate.edu"
    private const val NHC = "https://mapservices.weather.noaa.gov/tropical/rest/services/tropical/NHC_tropical_weather_summary/MapServer"
    private const val FIRES = "https://services3.arcgis.com/T4QMspbfLg3qTGWY/arcgis/rest/services/WFIGS_Incident_Locations_Current/FeatureServer/0"

    /** Meters a second. */
    private const val KNOT = 0.514444
    private const val MPH = 0.44704

    /** Points between two corners of a front. */
    private const val CURVE = 6
}
