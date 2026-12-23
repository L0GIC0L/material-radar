package com.l0gic0l.materialradar.radar

import kotlin.math.roundToInt

/**
 * What lies between [a] and [b], a share of [t] on the way from one to the other: both are moved along [motion] to
 * where their echoes are by then, and one fades into the other. Where [t] is 0 or 1 that is the picture itself. What
 * must not be mixed is only moved, and taken from the nearer of the two.
 */
class Glide(private val a: Sheet, private val b: Sheet, motion: Motion?, t: Float) {
    init { require(a.window == b.window && a.scale == b.scale && (motion == null || motion.window == a.window)) }

    private val w = a.window.width
    private val h = a.window.height
    private val across = (w + BLOCK - 1) / BLOCK
    private val down = (h + BLOCK - 1) / BLOCK

    /** How far it is, of 256. */
    private val part = (t * 256).roundToInt().coerceIn(0, 256)

    /** The motion in the middle of each block, in 256ths of a pixel. */
    private val right = motion?.rights ?: IntArray(across * down)
    private val below = motion?.belows ?: IntArray(across * down)
    private val typed = a.scale == Scale.TYPED

    private val most = if (typed) KIND - 1 else 4095

    /** Paints the [rows]; several can be at work on different ones. */
    fun paint(shades: IntArray, out: IntArray, rows: IntRange = 0 until h) {
        // The motion along a row of pixels, for the middle of each block, in 32nds of those 256ths.
        val ru = IntArray(across)
        val rv = IntArray(across)
        for (by in rows.first / BLOCK..rows.last / BLOCK) {
            val ways = IntArray(across) { way(it, by) }
            for (y in maxOf(rows.first, by * BLOCK)..minOf(rows.last, by * BLOCK + BLOCK - 1)) {
                val gy = Math.floorDiv(y - HALF, BLOCK)
                val g0 = maxOf(gy, 0) * across
                val g1 = minOf(gy + 1, down - 1) * across
                val f = (y - HALF and BLOCK - 1) * 2 + 1
                for (g in 0 until across) {
                    ru[g] = right[g0 + g] * (32 - f) + right[g1 + g] * f
                    rv[g] = below[g0 + g] * (32 - f) + below[g1 + g] * f
                }
                for (bx in 0 until across) {
                    val x = bx * BLOCK
                    if (ways[bx] == NOTHING) { java.util.Arrays.fill(out, y * w + x, y * w + minOf(x + BLOCK, w), 0); continue }
                    // In half a block it goes evenly from the middle of one to the middle of the next.
                    val before = maxOf(bx - 1, 0)
                    val after = minOf(bx + 1, across - 1)
                    half(ways[bx], x, y, ru[before] * 15 + ru[bx] * 17, (ru[bx] - ru[before]) * 2, rv[before] * 15 + rv[bx] * 17, (rv[bx] - rv[before]) * 2, shades, out)
                    half(ways[bx], x + HALF, y, ru[bx] * 31 + ru[after], (ru[after] - ru[bx]) * 2, rv[bx] * 31 + rv[after], (rv[after] - rv[bx]) * 2, shades, out)
                }
            }
        }
    }

    /** How a block is to be painted, by what is found where its pixels come from: the kind when there is only one, and nothing else to look out for. */
    private fun way(bx: Int, by: Int): Int {
        var l = Int.MAX_VALUE
        var r = Int.MIN_VALUE
        var u = Int.MAX_VALUE
        var d = Int.MIN_VALUE
        for (gy in maxOf(0, by - 1)..minOf(down - 1, by + 1)) for (g in gy * across + maxOf(0, bx - 1)..gy * across + minOf(across - 1, bx + 1)) {
            l = minOf(l, right[g])
            r = maxOf(r, right[g])
            u = minOf(u, below[g])
            d = maxOf(d, below[g])
        }
        val x = bx * BLOCK
        val y = by * BLOCK
        val rest = 256 - part
        // From the left, from above, up to the right and down, with a pixel to spare: first in a, then in b.
        val al = x - (r * part shr 16) - 2
        val at = y - (d * part shr 16) - 2
        val ar = x + BLOCK - (l * part shr 16) + 1
        val ab = y + BLOCK - (u * part shr 16) + 1
        val bl = x + (l * rest shr 16) - 1
        val bt = y + (u * rest shr 16) - 1
        val br = x + BLOCK + (r * rest shr 16) + 2
        val bb = y + BLOCK + (d * rest shr 16) + 2
        val kinds = a.found(al, at, ar, ab) or b.found(bl, bt, br, bb)
        return when {
            kinds == 0 -> NOTHING
            a.mixes && kinds and kinds - 1 == 0 && minOf(al, bl) >= 0 && minOf(at, bt) >= 0 && maxOf(ar, br) < w - 1 && maxOf(ab, bb) < h - 1 -> Integer.numberOfTrailingZeros(kinds)
            else -> CAREFUL
        }
    }

    /** Half a row of a block, from [x0] on, where the motion is [u0] and [v0] and changes by [du] and [dv] with each pixel, in 2^18ths of one. */
    private fun half(way: Int, x0: Int, y: Int, u0: Int, du: Int, v0: Int, dv: Int, shades: IntArray, out: IntArray) {
        val part = part
        val w = w
        // Where the pixel comes from in a and in b, in 2^16ths of a pixel.
        var ax = (x0 shl 16) - ((u0 shr 4) * part shr 6)
        var ay = (y shl 16) - ((v0 shr 4) * part shr 6)
        var bx = ax + (u0 shr 2)
        var by = ay + (v0 shr 2)
        val dax = 65536 - ((du shr 4) * part shr 6)
        val day = -((dv shr 4) * part shr 6)
        val dbx = dax + (du shr 2)
        val dby = day + (dv shr 2)
        val from = y * w + x0
        val to = y * w + minOf(x0 + HALF, w)
        if (way != CAREFUL) {
            val sa = a.strengths
            val sb = b.strengths
            val kind = way * KIND
            val most = most
            val rest = 256 - part
            for (i in from until to) {
                val s = sample(sa, (ay shr 16) * w + (ax shr 16), 1, w, ax shr 8 and 255, ay shr 8 and 255) * rest + sample(sb, (by shr 16) * w + (bx shr 16), 1, w, bx shr 8 and 255, by shr 8 and 255) * part shr 16
                out[i] = shades[kind + if (s < 0) 0 else if (s > most) most else s]
                ax += dax
                ay += day
                bx += dbx
                by += dby
            }
            return
        }
        for (i in from until to) {
            out[i] = shades[if (a.mixes) mixed(ax.inside(w), ay.inside(h), bx.inside(w), by.inside(h)) else if (part < 128) moved(a, ax.inside(w), ay.inside(h)) else moved(b, bx.inside(w), by.inside(h))]
            ax += dax
            ay += day
            bx += dbx
            by += dby
        }
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun Int.inside(size: Int) = if (this < 0) 0 else if (this > (size - 1 shl 16)) size - 1 shl 16 else this

    /** Between the four pixels at [i], [r] to the right and [d] further down: how strong it is, times 256. */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun sample(s: ShortArray, i: Int, r: Int, d: Int, fx: Int, fy: Int): Int {
        val p = s[i].toInt()
        val q = s[i + d].toInt()
        val top = (p shl 8) + (s[i + r] - p) * fx
        return top + (((q shl 8) + (s[i + d + r] - q) * fx - top) * fy shr 8)
    }

    /** The place in the table of colors, for wherever something is special: near the edge, or where rain and snow meet. */
    private fun mixed(ax: Int, ay: Int, bx: Int, by: Int): Int {
        val one = at(a, ax, ay)
        val other = at(b, bx, by)
        val s = (one * (256 - part) + other * part shr 16).coerceIn(0, most)
        if (!typed) return s
        // The one that has more to say here also says what it is.
        return s + KIND * if ((one / 256 - a.none) * (256 - part) >= (other / 256 - b.none) * part) kind(a, ax, ay) else kind(b, bx, by)
    }

    private fun at(sheet: Sheet, x: Int, y: Int) =
        sample(sheet.strengths, (y shr 16) * w + (x shr 16), if (x shr 16 < w - 1) 1 else 0, if (y shr 16 < h - 1) w else 0, x shr 8 and 255, y shr 8 and 255)

    /** The kind at a point is that of the strongest pixel around it, as those without anything have none. */
    private fun kind(sheet: Sheet, x: Int, y: Int): Int {
        val kinds = sheet.kinds ?: return sheet.kind
        val s = sheet.strengths
        val i = (y shr 16) * w + (x shr 16)
        val r = if (x shr 16 < w - 1) 1 else 0
        val d = if (y shr 16 < h - 1) w else 0
        var best = i
        if (s[i + r] > s[best]) best = i + r
        if (s[i + d] > s[best]) best = i + d
        if (s[i + d + r] > s[best]) best = i + d + r
        return kinds[best].toInt()
    }

    /** The nearest pixel as it is. */
    private fun moved(sheet: Sheet, x: Int, y: Int): Int {
        val i = (y + 32768 shr 16) * w + (x + 32768 shr 16)
        val s = sheet.strengths[i].toInt()
        return if (s == sheet.none) 0 else if (typed) s + KIND * (sheet.kinds?.get(i)?.toInt() ?: sheet.kind) else s
    }

    private companion object {
        const val BLOCK = Motion.BLOCK
        const val HALF = BLOCK / 2

        /** Colors for each kind. */
        const val KIND = 1024
        const val NOTHING = -1
        const val CAREFUL = 4
    }
}
