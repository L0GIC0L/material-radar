package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Alert
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

enum class Shape { POINT, LINE, AREA }

/** The small pictures on the map; [PILL] is a plate for the label, [WORDS] is the label alone. */
enum class Sign { TORNADO, ROTATION, HAIL, STORM, WIND, SNOW, ICE, RAIN, FLOOD, LIGHTNING, FIRE, OTHER, HURRICANE, TROPICAL, RADAR, PILL, WORDS, COLD, WARM, OCCLUDED, STATIONARY }

/** Something drawn over the map, with what is said about it when it is tapped. */
data class Mark(
    val shape: Shape,
    /** The point; the line; or the outline of an area, followed by its holes. */
    val rings: List<List<LatLon>>,
    val color: Int,
    val title: String,
    val text: String = "",
    /** Written on the map itself. */
    val label: String = "",
    val icon: Sign? = null,
    /** The width of a line, the radius of a dot or the size of a letter, in dp. */
    val size: Float = 2f,
    /** How much of its color an area is filled with, 0 to 1. */
    val fill: Float = 0f,
    val dashed: Boolean = false,
    /** Higher ones are drawn above, and stay when there is not room for all. */
    val rank: Int = 0,
    /** Where to read all of it. */
    val more: String? = null,
) {
    /** Whether it says the same as a warning that comes from the weather service itself. On the map a watch has its number, too. */
    fun isAbout(alert: Alert) = title.startsWith(alert.event)
}

object Marks {
    /** For the map: how each is drawn, but not what it says. */
    fun geoJson(marks: List<Mark>): String = buildJsonObject {
        put("type", "FeatureCollection")
        putJsonArray("features") {
            for (m in marks) addJsonObject {
                put("type", "Feature")
                putJsonObject("geometry") {
                    put("type", when (m.shape) { Shape.POINT -> "Point"; Shape.LINE -> "LineString"; Shape.AREA -> "Polygon" })
                    putJsonArray("coordinates") {
                        when (m.shape) {
                            Shape.POINT -> m.rings[0][0].let { add(round(it.lon)); add(round(it.lat)) }
                            Shape.LINE -> ring(m.rings[0])
                            Shape.AREA -> for (r in m.rings) addJsonArray { ring(if (r.first() == r.last()) r else r + r.first()) }
                        }
                    }
                }
                putJsonObject("properties") {
                    put("color", hex(m.color))
                    put("ink", if (light(m.color)) "#101010" else "#ffffff")
                    put("size", m.size)
                    put("fill", m.fill)
                    put("dashed", m.dashed)
                    put("label", m.label)
                    put("icon", m.icon?.name.orEmpty())
                    put("rank", m.rank)
                }
            }
        }
    }.toString()

    private fun JsonArrayBuilder.ring(points: List<LatLon>) { for (p in points) addJsonArray { add(round(p.lon)); add(round(p.lat)) } }

    /** Ten meters are plenty. */
    private fun round(x: Double) = Math.round(x * 1e4) / 1e4

    fun hex(color: Int): String = "#%06x".format(color and 0xFFFFFF)

    /** Whether dark letters read better on it than white ones. */
    fun light(color: Int): Boolean = 0.299 * (color shr 16 and 255) + 0.587 * (color shr 8 and 255) + 0.114 * (color and 255) > 140

    /** What is at a place or within [reach] meters of it: first points, then lines, then areas from the smallest to the largest. */
    fun at(marks: List<Mark>, place: LatLon, reach: Double): List<Mark> {
        val wide = cos(Math.toRadians(place.lat)) * METERS
        fun x(p: LatLon) = (p.lon - place.lon) * wide
        fun y(p: LatLon) = (p.lat - place.lat) * METERS
        val points = marks.filter { it.shape == Shape.POINT }.map { m -> m to m.rings[0][0].let { hypot(x(it), y(it)) } }.filter { it.second <= reach }.sortedBy { it.second }
        val lines = marks.filter { it.shape == Shape.LINE }.map { m -> m to m.rings[0].zipWithNext { a, b -> toSegment(x(a), y(a), x(b), y(b)) }.min() }.filter { it.second <= reach }.sortedBy { it.second }
        val areas = marks.filter { it.shape == Shape.AREA && inside(it.rings, place) }.map { m -> m to area(m.rings[0]) }.sortedBy { it.second }
        return (points + lines + areas).map { it.first }
    }

    /** Distance of the origin from a line between two points. */
    private fun toSegment(ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val length = dx * dx + dy * dy
        val t = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy)
    }

    /** Within the outline, but not in a hole: a line from there to the edge of the world crosses an odd number of sides. */
    private fun inside(rings: List<List<LatLon>>, p: LatLon): Boolean {
        var odd = false
        for (r in rings) for (i in r.indices) {
            val a = r[i]
            val b = r[(i + 1) % r.size]
            if ((a.lat > p.lat) != (b.lat > p.lat) && p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon) odd = !odd
        }
        return odd
    }

    private fun area(r: List<LatLon>): Double = abs(r.indices.sumOf { i -> r[(i + 1) % r.size].let { b -> r[i].lon * b.lat - b.lon * r[i].lat } }) / 2

    private const val METERS = 111_195.0
}
