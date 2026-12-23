package com.l0gic0l.materialradar.radar

/** A loaded picture: a byte for each pixel of [window], to be read by [scale]. */
class Frame(val data: ByteArray, val window: MapWindow, val scale: Scale)

/** Colors in frames. */
object Painter {
    /**
     * Writes the colors of [frame] to [out]. With [smooth] each pixel first takes the average of its
     * surroundings, in dBZ rather than in colors, so that a storm keeps its order from green to red.
     */
    fun paint(frame: Frame, lut: IntArray, smooth: Boolean, out: IntArray) {
        val data = frame.data
        when (if (smooth) frame.scale else Scale.CLOUDS) {
            // An empty pixel counts as a weak echo, not as none, or edges would lose too much.
            Scale.DBZ -> soften(frame, lut, out, mask = 0xFF, empty = 60)
            Scale.TYPED -> soften(frame, lut, out, mask = 63, empty = 3)
            Scale.KFT -> soften(frame, lut, out, mask = 0xFF, empty = 12)
            // Wind towards and away right next to each other is a tornado, not something to average out.
            else -> for (i in data.indices) out[i] = lut[data[i].toInt() and 0xFF]
        }
    }

    /** Averages the bits of [mask], weighted 1-2-1 both ways; the other bits come from the pixel itself. */
    private fun soften(frame: Frame, lut: IntArray, out: IntArray, mask: Int, empty: Int) {
        val d = frame.data
        val w = frame.window.width
        val h = frame.window.height
        for (y in 0 until h) {
            val up = if (y > 0) -w else 0
            val down = if (y < h - 1) w else 0
            for (x in 0 until w) {
                val i = y * w + x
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
                if (c or a or b or l or r or e or f or g or k == 0) { out[i] = 0; continue }
                // Weight of the neighbors that have an echo, out of 16.
                val there = (if (c != 0) 4 else 0) + (if (a != 0) 2 else 0) + (if (b != 0) 2 else 0) + (if (l != 0) 2 else 0) + (if (r != 0) 2 else 0) +
                    (if (e != 0) 1 else 0) + (if (f != 0) 1 else 0) + (if (g != 0) 1 else 0) + (if (k != 0) 1 else 0)
                if (c == 0 && there < 9) { out[i] = 0; continue }
                val sum = (c and mask) * 4 + ((a and mask) + (b and mask) + (l and mask) + (r and mask)) * 2 + (e and mask) + (f and mask) + (g and mask) + (k and mask) + (16 - there) * empty
                val kind = if (mask == 0xFF) 0 else (if (c != 0) c else maxOf(maxOf(a, b), maxOf(l, r))) and mask.inv()
                out[i] = lut[kind or (sum shr 4).coerceIn(1, mask)]
            }
        }
    }
}
