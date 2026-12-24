package com.l0gic0l.materialradar.map

import com.l0gic0l.materialradar.core.Mercator
import com.l0gic0l.materialradar.radar.WindField
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Specks that are carried along by the wind, each with the trail it leaves. They are kept in the coordinates
 * of the world, so that they stay where they are when the map is moved.
 */
class Drift(private val count: Int, seed: Int = 3) {
    private val random = Random(seed)
    private val x = DoubleArray(count * TRAIL)
    private val y = DoubleArray(count * TRAIL)

    /** Seconds left to live, and how many points of the trail there are. */
    private val life = FloatArray(count)
    private val length = IntArray(count)
    private val wind = FloatArray(2)
    private val screen = FloatArray(2)
    private val lines = FloatArray(count * 4)
    private var clock = 0f

    /** Moves everything on by [seconds]. */
    fun step(field: WindField, eye: Eye, width: Float, height: Float, seconds: Float) {
        // The trail gets a new point a few times a second; in between its head moves.
        clock += seconds
        val extend = clock >= SPACING
        if (extend) clock = 0f
        for (i in 0 until count) {
            val head = i * TRAIL
            life[i] -= seconds
            if (length[i] > 0) eye.toScreen(x[head], y[head], width, height, screen)
            val gone = length[i] == 0 || life[i] <= 0 || screen[0] !in -40f..width + 40 || screen[1] !in -40f..height + 40
            if (gone) {
                val at = eye.fromScreen(random.nextFloat() * width, random.nextFloat() * height, width, height)
                length[i] = if (field.sample(at.lat, at.lon, wind)) 1 else 0
                life[i] = 1.5f + random.nextFloat() * 3
                x[head] = Mercator.x(at.lon)
                y[head] = Mercator.y(at.lat)
                continue
            }
            if (!field.sample(Mercator.lat(y[head]), Mercator.lon(x[head].mod(1.0)), wind)) { length[i] = 0; continue }
            if (extend) {
                for (k in minOf(length[i], TRAIL - 1) downTo 1) { x[head + k] = x[head + k - 1]; y[head + k] = y[head + k - 1] }
                length[i] = minOf(length[i] + 1, TRAIL)
            }
            // As fast on the screen at every zoom, or it would stand still from afar and race from close by.
            x[head] += wind[0] * PACE * seconds / eye.world
            y[head] -= wind[1] * PACE * seconds / eye.world
        }
    }

    /** Hands out the pieces of the trails, from the head to the end, each age at once: x and y of both ends, one after the other. */
    fun trails(eye: Eye, width: Float, height: Float, draw: (age: Int, lines: FloatArray, count: Int) -> Unit) {
        for (k in 0 until TRAIL - 1) {
            var n = 0
            for (i in 0 until count) {
                if (length[i] < k + 2) continue
                val at = i * TRAIL + k
                eye.toScreen(x[at + 1], y[at + 1], width, height, screen)
                lines[n] = screen[0]
                lines[n + 1] = screen[1]
                eye.toScreen(x[at], y[at], width, height, screen)
                lines[n + 2] = screen[0]
                lines[n + 3] = screen[1]
                // Around the edge of the world a trail would cross the whole screen.
                if (hypot(lines[n] - lines[n + 2], lines[n + 1] - lines[n + 3]) < 60) n += 4
            }
            if (n > 0) draw(k, lines, n)
        }
    }

    companion object {
        /** Points in a trail. */
        const val TRAIL = 12

        /** Seconds between them. */
        private const val SPACING = 0.05f

        /** Dp a second for each meter a second. */
        private const val PACE = 7f
    }
}
