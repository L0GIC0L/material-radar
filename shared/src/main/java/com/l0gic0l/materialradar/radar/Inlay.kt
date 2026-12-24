package com.l0gic0l.materialradar.radar

import kotlin.math.roundToInt

/** Lays what a single station sees into the coarser picture of all of them. */
internal object Inlay {
    // All in half dBZ, as Scale.DBZ counts them.

    /** What an empty pixel counts as, -5 dBZ, and what an echo has to exceed to be shown, -3 dBZ. */
    private const val FLOOR = 55
    private const val SEEN = 59

    /** The station loses its say while it sees less than the mosaic by 6 to 14 dB, or more by 10 to 20 dB. */
    private const val LESS = 28f
    private const val LESS_BY = 16f
    private const val MORE = 40f
    private const val MORE_BY = 20f

    /**
     * [near] is the picture of the station, or null when there is none, and [wide] the mosaic of the same area with
     * a pixel for each [times] (1, 2, 4) of them each way; both are in [Scale.DBZ].
     *
     * A station shows every shower as it is. But it is blind right above itself, behind mountains, and for low rain
     * far away; it takes rain for ground where the wind stands still along its beam; and it sees birds and wind farms
     * as well. The mosaic has many eyes and has been cleaned. So the station counts wherever it sees about as much as
     * the mosaic within a kilometer or two; elsewhere the mosaic does, and where that is empty there is nothing. It also
     * fills the spots in the midst of a storm that the station leaves out because of a tower or a hill.
     */
    fun lay(near: ByteArray?, wide: ByteArray, width: Int, height: Int, times: Int): ByteArray {
        val out = ByteArray(width * height)
        if (wide.all { it.toInt() == 0 }) return out
        val w = width / times
        val h = height / times
        // Two pixels of the mosaic each way are about a kilometer, which is as much as it can tell apart.
        val cw = (w + 1) / 2
        val ch = (h + 1) / 2
        val shift = Integer.numberOfTrailingZeros(times * 2)

        val echo = BooleanArray(cw * ch)
        for (y in 0 until h) for (x in 0 until w) if (wide[y * w + x].toInt() != 0) echo[y / 2 * cw + x / 2] = true
        val around = BooleanArray(cw * ch) { i -> beside(i / cw, ch).any { y -> beside(i % cw, cw).any { x -> echo[y * cw + x] } } }

        val say = near?.let { trust(it, wide, width, height, w, h, cw, ch, shift) }
        val left = near?.let { holes(it, width, height, times * 2) }
        val says = Finer(cw, ch, times * 2)
        val stretched = Finer(w, h, times)
        val base = FloatArray(w * h) { strength(wide[it]).toFloat() }
        val share = FloatArray(width)
        val below = FloatArray(width)
        for (y in 0 until height) {
            if (times > 1) stretched.row(base, y, 0, below) else base.copyInto(below, 0, y * w, y * w + w)
            if (say != null) says.row(say, y, 0, share)
            for (x in 0 until width) {
                if (!around[(y shr shift) * cw + (x shr shift)]) continue
                val i = y * width + x
                val v = if (near == null || left == null || left[i]) below[x] else below[x] + (strength(near[i]) - below[x]) * share[x]
                if (v > SEEN) out[i] = v.roundToInt().toByte()
            }
        }
        return out
    }

    private fun strength(raw: Byte): Int = maxOf(raw.toInt() and 0xFF, FLOOR)
    private fun beside(i: Int, size: Int) = maxOf(0, i - 1)..minOf(size - 1, i + 1)

    /** For each cell, how much the station has to say there, from 0 to 1. */
    private fun trust(near: ByteArray, wide: ByteArray, width: Int, height: Int, w: Int, h: Int, cw: Int, ch: Int, shift: Int): FloatArray {
        val seen = IntArray(cw * ch)
        for (y in 0 until height) for (x in 0 until width) seen[(y shr shift) * cw + (x shr shift)] += strength(near[y * width + x])
        val known = IntArray(cw * ch)
        for (y in 0 until h) for (x in 0 until w) known[y / 2 * cw + x / 2] += strength(wide[y * w + x])
        val pixels = 1 shl shift * 2
        val less = FloatArray(cw * ch) { known[it] / 4f - seen[it] / pixels.toFloat() }
        return mean(mean(less, cw, ch), cw, ch).also { l -> for (i in l.indices) l[i] = (if (l[i] > 0) (LESS - l[i]) / LESS_BY else (MORE + l[i]) / MORE_BY).coerceIn(0f, 1f) }
    }

    /** Marks the empty pixels with an echo on all four sides, no more than [span] of them in a line. */
    private fun holes(near: ByteArray, width: Int, height: Int, span: Int): BooleanArray {
        fun between(start: Int, step: Int, count: Int, found: (Int) -> Unit) {
            var last = -1
            for (k in 0 until count) {
                if (near[start + k * step].toInt() == 0) continue
                if (last >= 0 && k - last - 1 <= span) for (j in last + 1 until k) found(start + j * step)
                last = k
            }
        }
        val across = BooleanArray(near.size)
        val out = BooleanArray(near.size)
        for (y in 0 until height) between(y * width, 1, width) { across[it] = true }
        for (x in 0 until width) between(x, width, height) { out[it] = across[it] }
        return out
    }

    /** Each cell averaged with the eight around it. */
    private fun mean(a: FloatArray, w: Int, h: Int): FloatArray = FloatArray(a.size) { i ->
        val x = i % w
        val y = i / w
        val left = if (x > 0) -1 else 0
        val right = if (x < w - 1) 1 else 0
        val up = if (y > 0) -w else 0
        val down = if (y < h - 1) w else 0
        fun row(j: Int) = a[j + left] + a[j] + a[j + right]
        (row(i + up) + row(i) + row(i + down)) / 9
    }
}
