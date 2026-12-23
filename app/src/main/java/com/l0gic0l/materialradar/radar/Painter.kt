package com.l0gic0l.materialradar.radar

/** A loaded picture: a byte for each pixel of [window], to be read by [scale]. */
class Frame(val data: ByteArray, val window: MapWindow, val scale: Scale)

/** Colors in frames. */
object Painter {
    /** Levels by which a picture is at most drawn finer than it is. */
    private const val FINER = 3

    /** The bits of a pixel that hold how strong it is, or 0 where pixels must not be mixed: wind towards and away right next to each other is a tornado, not something to average out. */
    private fun mask(scale: Scale) = when (scale) { Scale.DBZ, Scale.KFT -> 0xFF; Scale.TYPED -> 63; else -> 0 }

    /** An empty pixel counts as a weak echo, not as none, or edges would lose too much. */
    private fun empty(scale: Scale) = when (scale) { Scale.DBZ -> 60; Scale.TYPED -> 3; else -> 12 }

    /** What to paint of [frame]: all of it as it is, or, where the map shows more than it has pixels for, the part in [view] with a pixel a dp. */
    fun window(frame: Frame, view: Viewport, smooth: Boolean): MapWindow {
        val own = frame.window
        if (!smooth || mask(frame.scale) == 0) return own
        return MapWindow.around(view, own.zoom..own.zoom + FINER, 64).takeIf { it.zoom > own.zoom } ?: own
    }

    /**
     * Writes the colors of [frame] to [out], for its own window or a finer [window]. With [smooth] each pixel first
     * takes the average of its surroundings, in dBZ rather than in colors, so that a storm keeps its order from
     * green to red.
     */
    fun paint(frame: Frame, lut: IntArray, smooth: Boolean, out: IntArray, window: MapWindow = frame.window) {
        val d = frame.data
        val mask = if (smooth) mask(frame.scale) else 0
        if (window.zoom > frame.window.zoom) return enlarge(frame, lut, out, window, mask)
        if (mask == 0) { for (i in d.indices) out[i] = lut[d[i].toInt() and 0xFF]; return }
        val w = frame.window.width
        val h = frame.window.height
        val empty = empty(frame.scale)
        for (y in 0 until h) for (x in 0 until w) out[y * w + x] = lut[soft(d, w, h, x, y, mask, empty)]
    }

    /** A pixel with the bits of [mask] averaged over its surroundings, weighted 1-2-1 both ways; the other bits come from the pixel itself. 0 is no echo. */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun soft(d: ByteArray, w: Int, h: Int, x: Int, y: Int, mask: Int, empty: Int): Int {
        val i = y * w + x
        val up = if (y > 0) -w else 0
        val down = if (y < h - 1) w else 0
        val left = if (x > 0) -1 else 0
        val right = if (x < w - 1) 1 else 0
        val c = d[i].toInt() and 0xFF
        val a = d[i + up].toInt() and 0xFF
        val b = d[i + down].toInt() and 0xFF
        val l = d[i + left].toInt() and 0xFF
        val r = d[i + right].toInt() and 0xFF
        val e = d[i + up + left].toInt() and 0xFF
        val f = d[i + up + right].toInt() and 0xFF
        val g = d[i + down + left].toInt() and 0xFF
        val k = d[i + down + right].toInt() and 0xFF
        if (c or a or b or l or r or e or f or g or k == 0) return 0
        // Weight of the neighbors that have an echo, out of 16.
        val there = (if (c != 0) 4 else 0) + (if (a != 0) 2 else 0) + (if (b != 0) 2 else 0) + (if (l != 0) 2 else 0) + (if (r != 0) 2 else 0) +
            (if (e != 0) 1 else 0) + (if (f != 0) 1 else 0) + (if (g != 0) 1 else 0) + (if (k != 0) 1 else 0)
        if (c == 0 && there < 9) return 0
        val sum = (c and mask) * 4 + ((a and mask) + (b and mask) + (l and mask) + (r and mask)) * 2 + (e and mask) + (f and mask) + (g and mask) + (k and mask) + (16 - there) * empty
        val kind = if (mask == 0xFF) 0 else (if (c != 0) c else maxOf(maxOf(a, b), maxOf(l, r))) and mask.inv()
        return kind or (sum shr 4).coerceIn(1, mask)
    }

    /** Draws a coarse frame with curves in place of its squares: in between lie other strengths, not a mix of two colors. */
    private fun enlarge(frame: Frame, lut: IntArray, out: IntArray, window: MapWindow, mask: Int) {
        val own = frame.window
        val times = 1 shl window.zoom - own.zoom
        // Where the window begins in the frame. Around the date line the same place has two numbers.
        val left = (window.x - own.x * times).let { it - Math.floorDiv(it + window.world / 2, window.world) * window.world }
        val top = window.y - own.y * times
        val xs = maxOf(0, -left) until minOf(window.width, own.width * times - left)
        val ys = maxOf(0, -top) until minOf(window.height, own.height * times - top)
        out.fill(0)
        if (xs.isEmpty() || ys.isEmpty()) return
        // The pixels that matter, and two around them that shape the curves.
        val x0 = maxOf(0, (left + xs.first) / times - 2)
        val y0 = maxOf(0, (top + ys.first) / times - 2)
        val w = minOf(own.width, (left + xs.last) / times + 3) - x0
        val h = minOf(own.height, (top + ys.last) / times + 3) - y0
        val there = FloatArray(w * h)
        val strength = FloatArray(w * h)
        val kinds = arrayOfNulls<FloatArray>(4)
        val empty = empty(frame.scale)
        for (y in 0 until h) for (x in 0 until w) {
            val raw = soft(frame.data, own.width, own.height, x + x0, y + y0, mask, empty)
            if (raw == 0) continue
            val i = y * w + x
            there[i] = 1f
            strength[i] = (raw and mask).toFloat()
            val kind = if (mask == 0xFF) 0 else raw shr 6
            (kinds[kind] ?: FloatArray(w * h).also { kinds[kind] = it })[i] = 1f
        }
        val present = kinds.indices.filter { kinds[it] != null }
        if (present.isEmpty()) return
        val finer = Finer(w, h, times)
        val across = xs.last - xs.first + 1
        val share = FloatArray(across)
        val sum = FloatArray(across)
        val shares = if (present.size > 1) present.map { FloatArray(across) } else emptyList()
        for (y in ys) {
            val fy = top + y - y0 * times
            val fx = left + xs.first - x0 * times
            finer.row(there, fy, fx, share)
            finer.row(strength, fy, fx, sum)
            for (k in shares.indices) finer.row(kinds[present[k]]!!, fy, fx, shares[k])
            val start = y * window.width + xs.first
            for (x in 0 until across) {
                if (share[x] < 0.5f) continue
                var most = 0
                for (k in 1 until shares.size) if (shares[k][x] > shares[most][x]) most = k
                val value = (sum[x] / share[x]).coerceIn(1f, mask.toFloat())
                val whole = value.toInt()
                val base = present[most] shl 6
                out[start + x] = blend(lut[base or whole], lut[base or minOf(whole + 1, mask)], ((value - whole) * 256).toInt())
            }
        }
    }

    /** [share] of 256 parts of [b], the rest [a]; two channels at once. */
    private fun blend(a: Int, b: Int, share: Int): Int {
        if (a == b) return a
        val rest = 256 - share
        val one = ((a and 0xFF00FF) * rest + (b and 0xFF00FF) * share + 0x800080 ushr 8) and 0xFF00FF
        val other = ((a ushr 8 and 0xFF00FF) * rest + (b ushr 8 and 0xFF00FF) * share + 0x800080) and 0xFF00FF.inv()
        return one or other
    }
}
