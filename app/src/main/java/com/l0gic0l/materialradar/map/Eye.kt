package com.l0gic0l.materialradar.map

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Mercator
import com.l0gic0l.materialradar.radar.Viewport
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** From where the map is seen. [bearing] is what is up, in degrees from north. Lengths on the screen are in dp. */
data class Eye(val center: LatLon, val zoom: Double, val bearing: Double) {
    /** The width of the world. */
    val world: Double get() = 512 * 2.0.pow(zoom)
    val metersPerDp: Double get() = 2 * Mercator.HALF / world * cos(Math.toRadians(center.lat))

    fun toScreen(at: LatLon, width: Float, height: Float, out: FloatArray) = toScreen(Mercator.x(at.lon), Mercator.y(at.lat), width, height, out)

    /** Where a point of the unit square of the Mercator projection is on a screen of [width] by [height]. */
    fun toScreen(x: Double, y: Double, width: Float, height: Float, out: FloatArray) {
        val dx = (x - Mercator.x(center.lon)).let { it - Math.rint(it) } * world
        val dy = (y - Mercator.y(center.lat)) * world
        val turn = Math.toRadians(bearing)
        out[0] = (width / 2 + dx * cos(turn) + dy * sin(turn)).toFloat()
        out[1] = (height / 2 - dx * sin(turn) + dy * cos(turn)).toFloat()
    }

    fun fromScreen(x: Float, y: Float, width: Float, height: Float): LatLon {
        val dx = (x - width / 2) / world
        val dy = (y - height / 2) / world
        val turn = Math.toRadians(bearing)
        val mx = Mercator.x(center.lon) + dx * cos(turn) - dy * sin(turn)
        val my = Mercator.y(center.lat) + dx * sin(turn) + dy * cos(turn)
        return LatLon(Mercator.lat(my.coerceIn(0.0, 1.0)), Mercator.lon(mx.mod(1.0)))
    }

    /** What has to be loaded to fill the screen, upright. */
    fun viewport(width: Float, height: Float): Viewport {
        val turn = Math.toRadians(bearing)
        val c = abs(cos(turn)).toFloat()
        val s = abs(sin(turn)).toFloat()
        return Viewport(center, zoom, width * c + height * s, width * s + height * c)
    }
}
