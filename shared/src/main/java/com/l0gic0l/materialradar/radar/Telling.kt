package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.DistanceUnit
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.RadarColors
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Puts into words what the radar measured. */
object Telling {
    /** Rain in mm an hour, after Marshall and Palmer (Z = 200 R^1.6). Hail echoes far more than the water in it, so there is a limit. */
    fun rate(dbz: Double): Double = (10.0.pow(minOf(dbz, 53.0) / 10) / 200).pow(1 / 1.6)

    /** Fresh snow in cm an hour, at ten times the depth of its water. */
    private fun snow(dbz: Double): Double = (10.0.pow(dbz / 10) / 75).pow(0.5)

    /** Why nothing can be said about a point that no picture shows. It may well rain there. */
    fun silence(state: LoopState): String = when {
        state.problem != null -> "No radar"
        state.loading || state.slot == null -> "Loading"
        state.index in state.loaded -> "Outside the map"
        else -> "No radar"
    }

    /** What it is, and the number behind it. */
    fun of(r: Reading, units: Units): Pair<String, String> {
        val v = r.value
        fun rain() = "about ${units.rain(rate(v))}/h"
        return when (r.scale) {
            Scale.KNOTS -> if (abs(v) < 3) "Hardly any wind along the beam" to "" else (if (v > 0) "Wind away from the radar" else "Wind toward the radar") to "${units.speed(abs(v) * 0.514444)} along the beam"
            Scale.KFT -> "Storm top" to if (units.distance == DistanceUnit.MILES) "%,d ft".format(Locale.US, (v * 1000).roundToInt()) else "%.1f km".format(Locale.US, v * 0.3048)
            Scale.TYPED -> {
                val number = "${v.roundToInt()} dBZ"
                when (r.kind) {
                    Kind.SNOW -> when { v < 10 -> "Flurries"; v < 20 -> "Light snow"; v < 30 -> "Snow"; else -> "Heavy snow" } to if (v < 10) number else "$number, about ${units.snow(snow(v))}/h"
                    Kind.ICE -> (if (v < 40) "Freezing rain" else "Heavy freezing rain") to "$number, ${rain()}"
                    Kind.SLEET -> (if (v < 40) "Sleet" else "Heavy sleet") to number
                    else -> when { v < 18 -> "Drizzle"; v < 31 -> "Light rain"; v < 41 -> "Rain"; v < 51 -> "Heavy rain"; v < 56 -> "Torrential rain"; else -> "Torrential rain, maybe hail" } to if (v < 18) number else "$number, ${rain()}"
                }
            }
            else -> when { v < 18 -> "Faint echo"; v < 31 -> "Weak echo"; v < 41 -> "Echo"; v < 51 -> "Strong echo"; else -> "Very strong echo" } to "${v.roundToInt()} dBZ" + if (v < 18) "" else "; as rain, ${rain()}"
        }
    }
}

/** A bar of colors with numbers at places from 0 to 1 along it. */
class LegendBar(val name: String, val colors: List<Int>, val ticks: List<Pair<Float, String>>)

object Legend {
    private const val STEPS = 48

    fun of(scale: Scale, colors: RadarColors, tones: Tones, units: Units): List<LegendBar> {
        fun bar(name: String, from: Double, to: Double, ticks: List<Pair<Double, String>>, color: (Double) -> Int) =
            LegendBar(name, (0..STEPS).map { color(from + (to - from) * it / STEPS) or (0xFF shl 24) }, ticks.map { ((it.first - from) / (to - from)).toFloat() to it.second })
        return when (scale) {
            Scale.TYPED -> Kind.entries.map { k ->
                val to = if (k == Kind.RAIN) 65.0 else 45.0
                bar(k.label, 5.0, to, emptyList()) { RadarPalette.color(colors, tones, k, it) }
            }
            Scale.KNOTS -> RadarPalette.of(colors, scale, tones, false).let { lut ->
                listOf(bar(units.speed.label, -70.0, 70.0, listOf(-62.0 to "toward", -30.0 to speed(30, units), 0.0 to "0", 30.0 to speed(30, units), 64.0 to "away")) { lut[Scales.knots(it).toInt() and 0xFF] })
            }
            Scale.KFT -> RadarPalette.of(colors, scale, tones, false).let { lut ->
                val metric = units.distance != DistanceUnit.MILES
                listOf(bar(if (metric) "km" else "1,000 ft", 4.0, 66.0, (10..60 step 10).map { it.toDouble() to if (metric) "${(it * 0.3048).roundToInt()}" else "$it" }) { lut[Scales.top(it).toInt() and 0xFF] })
            }
            else -> listOf(bar("dBZ", 5.0, 75.0, (10..70 step 10).map { it.toDouble() to "$it" }) { RadarPalette.color(colors, tones, Kind.RAIN, it) })
        }
    }

    private fun speed(knots: Int, units: Units) = "${units.speed.of(knots * 0.514444).roundToInt()}"
}

/** Storms worth looking back at. The loop starts at [from], which is some time before the worst of it at [at]. */
enum class GreatStorm(val title: String, val note: String, val at: LatLon, val zoom: Double, val from: Instant) {
    TUSCALOOSA("Super Outbreak", "April 27, 2011: 219 tornadoes in a day; one of the worst crosses Tuscaloosa", LatLon(33.3, -87.4), 7.6, Instant.parse("2011-04-27T21:00:00Z")),
    JOPLIN("Joplin tornado", "May 22, 2011: an EF5 crosses the city", LatLon(37.08, -94.4), 8.0, Instant.parse("2011-05-22T21:45:00Z")),
    DERECHO12("North American derecho", "June 29, 2012: a wall of wind from Ohio to the Atlantic", LatLon(39.6, -81.5), 6.4, Instant.parse("2012-06-29T21:30:00Z")),
    SANDY("Hurricane Sandy", "October 29, 2012: landfall in New Jersey", LatLon(39.6, -74.8), 6.4, Instant.parse("2012-10-29T22:30:00Z")),
    MOORE("Moore tornado", "May 20, 2013: an EF5 south of Oklahoma City", LatLon(35.33, -97.5), 8.4, Instant.parse("2013-05-20T19:15:00Z")),
    ELRENO("El Reno tornado", "May 31, 2013: the widest ever measured, 2.6 miles", LatLon(35.5, -98.0), 8.2, Instant.parse("2013-05-31T22:30:00Z")),
    HARVEY("Hurricane Harvey", "August 25, 2017: landfall in Texas", LatLon(28.2, -96.9), 7.0, Instant.parse("2017-08-26T02:00:00Z")),
    MICHAEL("Hurricane Michael", "October 10, 2018: a category 5 comes ashore in Florida", LatLon(30.0, -85.4), 7.2, Instant.parse("2018-10-10T16:15:00Z")),
    IOWA("Midwest derecho", "August 10, 2020: gusts up to 126 mph in Iowa", LatLon(42.0, -92.2), 7.0, Instant.parse("2020-08-10T16:00:00Z")),
    IDA("Hurricane Ida", "August 29, 2021: landfall in Louisiana", LatLon(29.4, -90.2), 7.2, Instant.parse("2021-08-29T16:00:00Z")),
    MAYFIELD("Mayfield tornado", "December 10, 2021: 165 miles on the ground, by night", LatLon(36.7, -88.8), 7.4, Instant.parse("2021-12-11T02:15:00Z")),
    IAN("Hurricane Ian", "September 28, 2022: landfall in southwest Florida", LatLon(26.8, -82.3), 7.2, Instant.parse("2022-09-28T18:00:00Z")),
    HELENE("Hurricane Helene", "September 26, 2024: landfall in Florida", LatLon(30.1, -83.9), 6.8, Instant.parse("2024-09-27T02:15:00Z")),
}
