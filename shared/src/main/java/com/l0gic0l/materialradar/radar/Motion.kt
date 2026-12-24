package com.l0gic0l.materialradar.radar

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How what is on one picture has moved until the next: how far to the right and how far down, in pixels of [window],
 * known for the middle of each block of [BLOCK] pixels and blended in between.
 */
class Motion private constructor(val window: MapWindow, private val right: FloatArray, private val below: FloatArray) {
    private val across = blocks(window.width)
    private val down = blocks(window.height)

    /** In 256ths of a pixel, to calculate with whole numbers. */
    internal val rights by lazy { IntArray(right.size) { (right[it] * 256).roundToInt() } }
    internal val belows by lazy { IntArray(below.size) { (below[it] * 256).roundToInt() } }

    fun right(x: Double, y: Double): Double = at(right, x, y)
    fun below(x: Double, y: Double): Double = at(below, x, y)

    private fun at(of: FloatArray, x: Double, y: Double): Double {
        val fx = (x / BLOCK - 0.5).coerceIn(0.0, across - 1.0)
        val fy = (y / BLOCK - 0.5).coerceIn(0.0, down - 1.0)
        val i = fy.toInt() * across + fx.toInt()
        val r = if (fx.toInt() < across - 1) 1 else 0
        val b = if (fy.toInt() < down - 1) across else 0
        val sx = fx - fx.toInt()
        return (of[i] * (1 - sx) + of[i + r] * sx).let { it + (of[i + b] * (1 - sx) + of[i + b + r] * sx - it) * (fy - fy.toInt()) }
    }

    /** How far it gets in a time that is [times] as long. */
    fun goingOn(times: Float) = Motion(window, FloatArray(right.size) { right[it] * times }, FloatArray(below.size) { below[it] * times })

    /** The same for another section of the map, or at another size. */
    fun on(other: MapWindow): Motion {
        if (other == window) return this
        val times = 2.0.pow(window.zoom - other.zoom)
        val left = other.x * times - window.x
        val x0 = left - floor(left / window.world + 0.5) * window.world
        val y0 = other.y * times - window.y
        val wide = blocks(other.width)
        fun moved(of: FloatArray) = FloatArray(wide * blocks(other.height)) { i -> (at(of, x0 + (i % wide + 0.5) * BLOCK * times, y0 + (i / wide + 0.5) * BLOCK * times) / times).toFloat() }
        return Motion(other, moved(right), moved(below))
    }

    companion object {
        const val BLOCK = 16

        /** Pixels a side that are averaged before anything is compared; a block has as many of these cells. */
        private const val CELL = 4
        private const val SIDE = BLOCK / CELL

        /** How often the pictures are made half as wide, to find what has moved far. */
        private const val LEVELS = 5
        private const val ROUNDS = 2
        private const val STEPS = 20

        /** How much neighbors stick together, and how much the motion so far is believed. */
        private const val STIFF = 12f
        private const val BELIEF = 1.5f

        /** From this difference in dB on it is rather something new than something that moved. */
        private const val NEW = 12f

        private fun blocks(pixels: Int) = (pixels + BLOCK - 1) / BLOCK

        /**
         * Lays [a] and [b] over each other, first small and coarse, then finer and finer, and each time moves every
         * block to where both match best, together with its neighbors. [before] is the motion so far, in a time that
         * goes [times] into this one; where there is nothing to be seen, it goes on like that. Null for pictures
         * that have nothing in common.
         */
        fun between(a: Frame, b: Frame, before: Motion? = null, times: Float = 1f): Motion? {
            val window = a.window.common(b.window) ?: return null
            val levels = mutableListOf(cells(a, window) to cells(b, window))
            while (levels.size < LEVELS && levels.last().first.run { minOf(w, h) } >= 24) levels += levels.last().let { (x, y) -> x.half() to y.half() }
            val hint = before?.on(window)
            var u = Cells(0, 0, FloatArray(0))
            var v = u
            for ((level, pair) in levels.withIndex().reversed()) {
                val (one, other) = pair
                val w = (one.w + SIDE - 1) / SIDE
                val h = (one.h + SIDE - 1) / SIDE
                val scale = CELL shl level
                fun known(of: FloatArray?) = Cells(w, h, FloatArray(w * h) { i -> if (hint == null || of == null) 0f else (hint.at(of, (i % w + 0.5) * SIDE * scale, (i / w + 0.5) * SIDE * scale) * times / scale).toFloat() })
                val hu = known(hint?.right)
                val hv = known(hint?.below)
                if (level == levels.lastIndex) { u = hu.copy(); v = hv.copy() } else { u = u.twice(w, h); v = v.twice(w, h) }
                repeat(ROUNDS) { fit(one, other, u, v, hu, hv, if (hint == null) 0f else BELIEF) }
            }
            return Motion(window, FloatArray(u.of.size) { u.of[it] * CELL }, FloatArray(v.of.size) { v.of[it] * CELL })
        }

        private class Cells(val w: Int, val h: Int, val of: FloatArray) {
            fun copy() = Cells(w, h, of.copyOf())

            fun half(): Cells {
                val nw = (w + 1) / 2
                return Cells(nw, (h + 1) / 2, FloatArray(nw * ((h + 1) / 2)) { i ->
                    val x = i % nw * 2
                    val y = i / nw * 2
                    val r = if (x < w - 1) 1 else 0
                    val b = if (y < h - 1) w else 0
                    (of[y * w + x] + of[y * w + x + r] + of[y * w + x + b] + of[y * w + x + b + r]) / 4
                })
            }

            /** Motion for a level with twice the pixels, in which everything goes twice as far. */
            fun twice(nw: Int, nh: Int) = Cells(nw, nh, FloatArray(nw * nh).also { out ->
                for (y in 0 until nh) for (x in 0 until nw) out[y * nw + x] = 2 * at((x + 0.5f) * w / nw - 0.5f, (y + 0.5f) * h / nh - 0.5f)
            })

            fun at(x: Float, y: Float): Float {
                val fx = x.coerceIn(0f, w - 1f)
                val fy = y.coerceIn(0f, h - 1f)
                val ix = fx.toInt()
                val iy = fy.toInt()
                val i = iy * w + ix
                val r = if (ix < w - 1) 1 else 0
                val b = if (iy < h - 1) w else 0
                val sx = fx - ix
                val top = of[i] + (of[i + r] - of[i]) * sx
                val bottom = of[i + b] + (of[i + b + r] - of[i + b]) * sx
                return top + (bottom - top) * (fy - iy)
            }
        }

        /** What a pixel counts for: dBZ above drizzle, and for everything else something of the same size. */
        private fun weights(scale: Scale) = FloatArray(256) { raw ->
            val value = when (scale) {
                Scale.DBZ -> Scales.dbzAt(raw) - 5
                Scale.TYPED -> if (raw and 63 == 0) 0.0 else Scales.typedDbzAt(raw) - 5
                Scale.KNOTS -> abs(Scales.knotsAt(raw))
                Scale.KFT -> Scales.topAt(raw)
                else -> raw * 60 / 255.0
            }
            if (raw == 0) 0f else value.coerceIn(0.0, 55.0).toFloat()
        }

        private fun cells(frame: Frame, window: MapWindow): Cells {
            val own = frame.window
            val weights = weights(frame.scale)
            val side = CELL shl own.zoom - window.zoom
            val left = own.leftOf(window)
            val top = (window.y shl own.zoom - window.zoom) - own.y
            val w = (window.width + CELL - 1) / CELL
            val h = (window.height + CELL - 1) / CELL
            val out = FloatArray(w * h)
            for (cy in 0 until h) for (cx in 0 until w) {
                val x0 = left + cx * side
                val y0 = top + cy * side
                val x1 = minOf(x0 + side, own.width)
                val y1 = minOf(y0 + side, own.height)
                var sum = 0f
                for (y in y0 until y1) for (i in y * own.width + x0 until y * own.width + x1) sum += weights[frame.data[i].toInt() and 0xFF]
                out[cy * w + cx] = sum / ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
            }
            return Cells(w, h, out)
        }

        /**
         * One round: with [a] and [b] each moved half the way as far as is known, looks in which direction what is
         * left of the difference gets smaller, and has the blocks agree on it.
         */
        private fun fit(a: Cells, b: Cells, u: Cells, v: Cells, hu: Cells, hv: Cells, belief: Float) {
            val w = a.w
            val h = a.h
            val mean = FloatArray(w * h)
            val gone = FloatArray(w * h)
            for (y in 0 until h) {
                val by = (y + 0.5f) / SIDE - 0.5f
                for (x in 0 until w) {
                    val bx = (x + 0.5f) / SIDE - 0.5f
                    val du = u.at(bx, by) / 2
                    val dv = v.at(bx, by) / 2
                    val one = a.at(x - du, y - dv)
                    val other = b.at(x + du, y + dv)
                    mean[y * w + x] = (one + other) / 2
                    gone[y * w + x] = other - one
                }
            }
            val n = u.w * u.h
            val xx = FloatArray(n)
            val xy = FloatArray(n)
            val yy = FloatArray(n)
            val xt = FloatArray(n)
            val yt = FloatArray(n)
            for (y in 0 until h) {
                val up = if (y > 0) -w else 0
                val down = if (y < h - 1) w else 0
                for (x in 0 until w) {
                    val i = y * w + x
                    val l = if (x > 0) -1 else 0
                    val r = if (x < w - 1) 1 else 0
                    val gx = (mean[i + up + r] - mean[i + up + l] + 2 * (mean[i + r] - mean[i + l]) + mean[i + down + r] - mean[i + down + l]) / 8
                    val gy = (mean[i + down + l] - mean[i + up + l] + 2 * (mean[i + down] - mean[i + up]) + mean[i + down + r] - mean[i + up + r]) / 8
                    if (gx == 0f && gy == 0f) continue
                    val d = gone[i]
                    val counts = 1 / (1 + d / NEW * (d / NEW)) / (SIDE * SIDE)
                    val g = y / SIDE * u.w + x / SIDE
                    xx[g] += gx * gx * counts
                    xy[g] += gx * gy * counts
                    yy[g] += gy * gy * counts
                    xt[g] += gx * d * counts
                    yt[g] += gy * d * counts
                }
            }
            for (q in arrayOf(xx, xy, yy, xt, yt)) blur(q, u.w, u.h)
            // What each block would like, before it listens to its neighbors.
            val pu = FloatArray(n) { xx[it] * u.of[it] + xy[it] * v.of[it] - xt[it] + belief * hu.of[it] }
            val pv = FloatArray(n) { xy[it] * u.of[it] + yy[it] * v.of[it] - yt[it] + belief * hv.of[it] }
            val au = FloatArray(n)
            val av = FloatArray(n)
            repeat(STEPS) {
                around(u.of, u.w, u.h, au)
                around(v.of, u.w, u.h, av)
                for (i in 0 until n) {
                    val a11 = xx[i] + STIFF + belief
                    val a22 = yy[i] + STIFF + belief
                    val ru = pu[i] + STIFF * au[i]
                    val rv = pv[i] + STIFF * av[i]
                    val det = a11 * a22 - xy[i] * xy[i]
                    u.of[i] = (a22 * ru - xy[i] * rv) / det
                    v.of[i] = (a11 * rv - xy[i] * ru) / det
                }
            }
        }

        /** The average of the eight neighbors, those at the corners counting half. */
        private fun around(q: FloatArray, w: Int, h: Int, out: FloatArray) {
            for (y in 0 until h) {
                val up = if (y > 0) -w else 0
                val down = if (y < h - 1) w else 0
                for (x in 0 until w) {
                    val i = y * w + x
                    val l = if (x > 0) -1 else 0
                    val r = if (x < w - 1) 1 else 0
                    out[i] = (q[i + up] + q[i + down] + q[i + l] + q[i + r]) / 6 + (q[i + up + l] + q[i + up + r] + q[i + down + l] + q[i + down + r]) / 12
                }
            }
        }

        /** Averages three by three. */
        private fun blur(q: FloatArray, w: Int, h: Int) {
            val row = FloatArray(q.size) { i -> val x = i % w; q[i] + q[if (x > 0) i - 1 else i] + q[if (x < w - 1) i + 1 else i] }
            for (i in q.indices) { val y = i / w; q[i] = (row[i] + row[if (y > 0) i - w else i] + row[if (y < h - 1) i + w else i]) / 9 }
        }
    }
}
