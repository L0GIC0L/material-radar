package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Mercator
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the map shows: its middle, its zoom as MapLibre counts it, and its size in dp. */
data class Viewport(val center: LatLon, val zoom: Double, val width: Float, val height: Float)

/** A square picture of a tile service, and where its corner goes in the window it belongs to. */
data class Tile(val zoom: Int, val x: Int, val y: Int, val left: Int, val top: Int)

/**
 * A rectangle of the world, in pixels of a pyramid in which level [zoom] shows the world as a square of
 * 256 · 2^zoom pixels. [x] may run past the edges of the world, where it starts over.
 */
data class MapWindow(val zoom: Int, val x: Int, val y: Int, val width: Int, val height: Int) {
    val world: Int get() = 256 shl zoom
    val west: Double get() = Mercator.lon(x.toDouble() / world)
    val east: Double get() = Mercator.lon((x + width).toDouble() / world)
    val north: Double get() = Mercator.lat(y.toDouble() / world)
    val south: Double get() = Mercator.lat((y + height).toDouble() / world)

    /** West, south, east, north in meters of EPSG:3857, as map servers ask for them. */
    fun bbox(): String {
        fun meters(pixels: Int) = (pixels.toDouble() / world * 2 - 1) * Mercator.HALF
        return "%.2f,%.2f,%.2f,%.2f".format(Locale.US, meters(x), -meters(y + height), meters(x + width), -meters(y))
    }

    /** The tiles of [size] pixels that make up the window. */
    fun tiles(size: Int): List<Tile> {
        val level = zoom - Integer.numberOfTrailingZeros(size / 256)
        val across = 1 shl level
        return (Math.floorDiv(y, size)..Math.floorDiv(y + height - 1, size)).filter { it in 0 until across }.flatMap { ty ->
            (Math.floorDiv(x, size)..Math.floorDiv(x + width - 1, size)).map { tx -> Tile(level, tx.mod(across), ty, tx * size - x, ty * size - y) }
        }
    }

    /** The pixel a place is on, counted along the rows, or -1 when it is outside. */
    fun index(at: LatLon): Int {
        val px = floor(Mercator.x(at.lon) * world).toInt().minus(x).mod(world)
        val py = floor(Mercator.y(at.lat) * world).toInt() - y
        return if (px < width && py in 0 until height) py * width + px else -1
    }

    /** Where [other], which is not finer than this, begins in the rows of this one, in its pixels. Around the date line the same place has two numbers. */
    fun leftOf(other: MapWindow): Int = ((other.x shl zoom - other.zoom) - x).let { it - Math.floorDiv(it + world / 2, world) * world }

    /** What this one and [other] both show, in pixels of the coarser one, or null when they lie apart. */
    fun common(other: MapWindow): MapWindow? {
        val level = minOf(zoom, other.zoom)
        // Pixels that are only partly inside do not count.
        fun MapWindow.whole(from: Int, size: Int) = (1 shl zoom - level).let { -Math.floorDiv(-from, it) to Math.floorDiv(from + size, it) }
        val (x0, x1) = whole(x, width)
        val (y0, y1) = whole(y, height)
        val (ox0, ox1) = other.whole(other.x, other.width)
        val (oy0, oy1) = other.whole(other.y, other.height)
        // Around the date line the same place has two numbers.
        val world = 256 shl level
        val shift = -Math.floorDiv(ox0 - x0 + world / 2, world) * world
        val west = maxOf(x0, ox0 + shift)
        val east = minOf(x1, ox1 + shift)
        val north = maxOf(y0, oy0)
        val south = minOf(y1, oy1)
        return if (east > west && south > north) MapWindow(level, west, north, east - west, south - north) else null
    }

    /** Whether all of [view] lies inside. */
    fun covers(view: Viewport): Boolean {
        val scale = 2.0.pow(zoom - 1 - view.zoom)
        val w = view.width * scale
        val h = view.height * scale
        val left = (Mercator.x(view.center.lon) * world - w / 2 - x).let { it - floor(it / world) * world }
        val top = Mercator.y(view.center.lat) * world - h / 2
        return (left + w <= width + 1 || width >= world) && (top >= y - 1 || y <= 0) && (top + h <= y + height + 1 || y + height >= world)
    }

    companion object {
        /** More than this makes pictures too big to keep an hour of. */
        const val MOST_PIXELS = 1_150_000L

        /** The window to load for [view]: a little more than is visible, at a pixel a dp as far as the service goes, on a [grid] that makes neighbors share pictures. */
        fun around(view: Viewport, levels: IntRange, grid: Int): MapWindow {
            var margin = 1.5
            var level = levelFor(view, levels)
            while (true) {
                val scale = 2.0.pow(level - 1 - view.zoom)
                val pixels = view.width * scale * margin * (view.height * scale * margin)
                if (pixels <= MOST_PIXELS || margin <= 1.1 && level == levels.first) break
                if (margin > 1.1) margin -= 0.2 else level--
            }
            val world = 256 shl level
            val scale = 2.0.pow(level - 1 - view.zoom)
            val step = minOf(grid, world)
            fun span(middle: Double, size: Double) = (floor((middle - size / 2) / step) * step).toInt() to (ceil((middle + size / 2) / step) * step).toInt()
            val (west, east) = span(Mercator.x(view.center.lon) * world, view.width * scale * margin)
            val (north, south) = span(Mercator.y(view.center.lat) * world, view.height * scale * margin).let { (a, b) -> a.coerceIn(0, world - step) to b.coerceIn(step, world) }
            return if (east - west >= world) MapWindow(level, 0, north, world, south - north) else MapWindow(level, west, north, east - west, south - north)
        }

        /** [current] as long as it still does for [view]. */
        fun next(current: MapWindow?, view: Viewport, levels: IntRange, grid: Int): MapWindow {
            val fresh = around(view, levels, grid)
            return if (current != null && current.zoom == fresh.zoom && current.covers(view)) current else fresh
        }

        private fun levelFor(view: Viewport, levels: IntRange) = (view.zoom + 1).roundToInt().coerceIn(levels)
    }
}
