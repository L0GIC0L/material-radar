package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.StateJson
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The wind 10 m above the ground on a grid, in m/s to the east ([u]) and to the north ([v]), row by row from the south. */
class WindField(private val south: Double, private val west: Double, private val step: Double, private val rows: Int, private val columns: Int, private val u: FloatArray, private val v: FloatArray) {
    /** Writes the wind at a place to [out], east and north, or returns false where it is not known. */
    fun sample(lat: Double, lon: Double, out: FloatArray): Boolean {
        val y = (lat - south) / step
        val x = (lon - west).mod(360.0) / step
        val row = floor(y).toInt()
        val column = floor(x).toInt()
        if (row < 0 || row > rows - 1 || column > columns - 1) return false
        val up = minOf(row + 1, rows - 1)
        val right = minOf(column + 1, columns - 1)
        val dy = (y - row).toFloat()
        val dx = (x - column).toFloat()
        fun mix(a: FloatArray): Float {
            val low = a[row * columns + column] * (1 - dx) + a[row * columns + right] * dx
            val high = a[up * columns + column] * (1 - dx) + a[up * columns + right] * dx
            return low * (1 - dy) + high * dy
        }
        out[0] = mix(u)
        out[1] = mix(v)
        return !out[0].isNaN() && !out[1].isNaN()
    }

    fun at(place: LatLon): Pair<Float, Float>? = FloatArray(2).let { if (sample(place.lat, place.lon, it)) it[0] to it[1] else null }

    companion object {
        /** The American global model, served by the ocean observing system of the Pacific islands. Two questions where the view crosses Greenwich. */
        fun urls(view: Viewport, now: Instant): List<String> {
            // One and a half times the view, so that a little panning needs nothing new.
            val w = MapWindow.around(view.copy(width = view.width * 1.5f, height = view.height * 1.5f), 0..22, 256)
            val stride = ceil(maxOf(w.east - w.west, w.north - w.south) / GRID / MOST).toInt().coerceAtLeast(1)
            val snap = GRID * stride
            val south = (floor(w.south / snap) * snap).coerceAtLeast(-90.0)
            val north = (ceil(w.north / snap) * snap).coerceAtMost(90.0)
            val west = floor(w.west / snap) * snap
            val east = minOf(ceil(w.east / snap) * snap, west + 360 - snap)
            val from = west.mod(360.0)
            val to = from + east - west
            val parts = if (to < 360) listOf(from to to) else listOf(from to 360 - GRID, (from + ceil((360 - from) / snap) * snap - 360) to to - 360)
            val time = "%5B($now)%5D"
            return parts.map { (a, b) ->
                val area = "%5B($south):$stride:($north)%5D%5B($a):$stride:($b)%5D"
                "https://pae-paha.pacioos.hawaii.edu/erddap/griddap/ncep_global.json?ugrd10m$time$area,vgrd10m$time$area"
            }
        }

        fun parse(texts: List<String>): WindField? {
            val points = texts.flatMap { t -> StateJson.parseToJsonElement(t).jsonObject.getValue("table").jsonObject.getValue("rows").jsonArray.map { r -> r.jsonArray.let { a -> DoubleArray(4) { a[it + 1].jsonPrimitive.doubleOrNull ?: Double.NaN } } } }
            // Counted from 0 to 360, the area may be in two halves.
            val split = texts.size > 1
            for (p in points) if (split && p[1] >= 180) p[1] -= 360.0
            val lats = points.map { it[0] }.distinct().sorted()
            val lons = points.map { it[1] }.distinct().sorted()
            if (lats.size < 2 || lons.size < 2) return null
            val step = lats[1] - lats[0]
            val u = FloatArray(lats.size * lons.size) { Float.NaN }
            val v = u.copyOf()
            for (p in points) {
                val i = Math.round((p[0] - lats[0]) / step).toInt() * lons.size + Math.round((p[1] - lons[0]) / step).toInt()
                if (i !in u.indices) return null
                u[i] = p[2].toFloat()
                v[i] = p[3].toFloat()
            }
            return WindField(lats[0], lons[0], step, lats.size, lons.size, u, v)
        }

        /** Degrees between two points of the model. */
        private const val GRID = 0.5

        /** Points along the longer side; more are not seen. */
        private const val MOST = 48
    }
}
