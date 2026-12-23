package com.l0gic0l.materialradar.core

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlinx.serialization.Serializable

private const val EARTH = 6_371_008.8

@Serializable
data class LatLon(val lat: Double, val lon: Double) {
    /** Along the ground, in meters. */
    fun distanceTo(other: LatLon): Double {
        val dLat = Math.toRadians(other.lat - lat)
        val dLon = Math.toRadians(other.lon - lon)
        val h = sin(dLat / 2).let { it * it } + cos(Math.toRadians(lat)) * cos(Math.toRadians(other.lat)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH * asin(sqrt(h.coerceAtMost(1.0)))
    }

    /** The direction to set out in, in degrees clockwise from north. */
    fun bearingTo(other: LatLon): Double {
        val a = Math.toRadians(lat)
        val b = Math.toRadians(other.lat)
        val d = Math.toRadians(other.lon - lon)
        return (Math.toDegrees(atan2(sin(d) * cos(b), cos(a) * sin(b) - sin(a) * cos(b) * cos(d))) + 360) % 360
    }

    /** Where one gets to by going [meters] in the direction [bearing]. */
    fun travel(bearing: Double, meters: Double): LatLon {
        val d = meters / EARTH
        val a = Math.toRadians(lat)
        val t = Math.toRadians(bearing)
        val b = asin(sin(a) * cos(d) + cos(a) * sin(d) * cos(t))
        val l = Math.toRadians(lon) + atan2(sin(t) * sin(d) * cos(a), cos(d) - sin(a) * sin(b))
        return LatLon(Math.toDegrees(b), (Math.toDegrees(l) + 540) % 360 - 180)
    }

    /** As 40.44° N, 80.00° W. */
    fun label(): String = "%.2f° %s, %.2f° %s".format(java.util.Locale.US, kotlin.math.abs(lat), if (lat < 0) "S" else "N", kotlin.math.abs(lon), if (lon < 0) "W" else "E")

    /** To about a kilometer, which is all a weather service needs to know. */
    fun coarse() = LatLon((lat * 100).roundToInt() / 100.0, (lon * 100).roundToInt() / 100.0)

    companion object {
        private const val NUMBER = """([-+]?\d{1,3}(?:\.\d+)?)\s*°?"""
        private val WRITTEN = Regex("""([NS])?\s*$NUMBER\s*([NS])?(?:\s*,\s*|\s+)([EW])?\s*$NUMBER\s*([EW])?""", RegexOption.IGNORE_CASE)

        /** Coordinates as people write them, such as 40.44, -79.99 or 40.44° N, 79.99° W; null for anything else. */
        fun parse(text: String): LatLon? {
            val (n, lat, north, e, lon, east) = WRITTEN.matchEntire(text.trim())?.destructured ?: return null
            fun signed(value: String, side: String, minus: String) = value.toDouble() * if (side.equals(minus, true)) -1 else 1
            return LatLon(signed(lat, n + north, "S"), signed(lon, e + east, "W")).takeIf { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
        }
    }
}

/** The square map of the web: x and y run from 0 at its top left corner to 1. */
object Mercator {
    const val MAX_LAT = 85.0511287798066

    /** Half the width of the map in meters, for services that count in EPSG:3857. */
    const val HALF = 20037508.342789244

    fun x(lon: Double): Double = (lon + 180) / 360

    fun y(lat: Double): Double {
        val a = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
        return ((1 - ln(tan(a) + 1 / cos(a)) / PI) / 2).coerceIn(0.0, 1.0)
    }

    fun lon(x: Double): Double = x * 360 - 180

    fun lat(y: Double): Double = Math.toDegrees(2 * atan(exp((1 - 2 * y) * PI)) - PI / 2)
}

private val POINTS = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
private val WORDS = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

/** One of sixteen compass points. */
fun compass(degrees: Double): String = POINTS[(degrees / 22.5).roundToInt().mod(16)]

/** One of eight directions, written out. */
fun compassWord(degrees: Double): String = WORDS[(degrees / 45).roundToInt().mod(8)]
