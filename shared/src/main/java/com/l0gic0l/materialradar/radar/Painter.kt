package com.l0gic0l.materialradar.radar

import kotlin.math.roundToInt

/** A loaded picture: a byte for each pixel of [window], to be read by [scale]. */
class Frame(val data: ByteArray, val window: MapWindow, val scale: Scale)

/**
 * What a frame shows on each pixel of [window], ready to get its colors or to be mixed with another one: how strong it
 * is, in sixteenths of a step of [scale], and of which kind. Nothing counts as [none], which is too weak to be seen.
 */
class Sheet internal constructor(val window: MapWindow, val scale: Scale, internal val none: Int, /** Whether strengths may be averaged. */ internal val mixes: Boolean) {
    internal val strengths = ShortArray(window.width * window.height).also { if (none != 0) it.fill(none.toShort()) }

    /** The kind of each pixel, or null when all are of the same [kind]. */
    internal var kinds: ByteArray? = null
    internal var kind = -1

    private val across = (window.width + BLOCK - 1) / BLOCK
    private val down = (window.height + BLOCK - 1) / BLOCK

    /** A bit for each kind that is found in a block; none where there is nothing. */
    private val found = ByteArray(across * down)

    @Suppress("NOTHING_TO_INLINE")
    internal inline fun put(i: Int, strength: Int, of: Int) {
        strengths[i] = strength.toShort()
        if (of != kind) { if (kind < 0) kind = of else if (kinds == null) kinds = ByteArray(strengths.size) { kind.toByte() } }
        kinds?.set(i, of.toByte())
    }

    internal fun done(): Sheet {
        if (kind < 0) kind = 0
        val w = window.width
        for (y in 0 until window.height) for (bx in 0 until across) {
            val block = y / BLOCK * across + bx
            var has = found[block].toInt()
            // All that can be there is.
            if (has == (if (kinds == null) 1 shl kind else 15)) continue
            for (i in y * w + bx * BLOCK until y * w + minOf(bx * BLOCK + BLOCK, w)) if (strengths[i].toInt() != none) has = has or (1 shl (kinds?.get(i)?.toInt() ?: kind))
            found[block] = has.toByte()
        }
        return this
    }

    /** Which kinds there are from [x0] and [y0] up to [x1] and [y1], or a little around that: a bit for each. */
    internal fun found(x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var all = 0
        for (y in (y0 / BLOCK).coerceIn(0, down - 1)..(y1 / BLOCK).coerceIn(0, down - 1)) for (x in (x0 / BLOCK).coerceIn(0, across - 1)..(x1 / BLOCK).coerceIn(0, across - 1)) all = all or found[y * across + x].toInt()
        return all
    }

    private companion object { const val BLOCK = Motion.BLOCK }
}

/** Colors in frames. */
object Painter {
    /** Levels by which a picture is at most drawn finer than it is. */
    private const val FINER = 3

    /** The bits of a pixel that hold how strong it is, or 0 where pixels must not be mixed: wind towards and away right next to each other is a tornado, not something to average out. */
    private fun mask(scale: Scale) = when (scale) { Scale.DBZ, Scale.KFT -> 0xFF; Scale.TYPED -> 63; else -> 0 }

    /** An empty pixel counts as a weak echo, not as none, or edges would lose too much. */
    private fun empty(scale: Scale) = when (scale) { Scale.DBZ -> 60; Scale.TYPED -> 3; else -> 12 }

    /** What nothing counts as when something moves in or fades: as far below what can just be seen as most echoes end above it. */
    private fun none(scale: Scale, hideWeak: Boolean) = 16 * when (scale) { Scale.DBZ -> if (hideWeak) 60 else 25; Scale.TYPED -> if (hideWeak) 2 else -12; else -> 0 }

    /** What to paint of a picture of [own]: all of it as it is, or, where the map shows more than it has pixels for, the part in [view] with a pixel a dp. */
    fun window(own: MapWindow, scale: Scale, view: Viewport, smooth: Boolean): MapWindow {
        if (!smooth || mask(scale) == 0) return own
        return MapWindow.around(view, own.zoom..own.zoom + FINER, 64).takeIf { it.zoom > own.zoom } ?: own
    }

    /**
     * Writes the colors of [frame] to [out], for its own window or another, possibly finer [window]. With [smooth] each
     * pixel first takes the average of its surroundings, in dBZ rather than in colors, so that a storm keeps its order
     * from green to red.
     */
    fun paint(frame: Frame, lut: IntArray, smooth: Boolean, out: IntArray, window: MapWindow = frame.window) =
        paint(sheet(frame, window, smooth, hideWeak = false), shades(lut, frame.scale), out)

    /** Sixteen colors for each step of a scale, of which [lut] has one each. Next to something that cannot be seen a color gets fainter, but not darker. */
    fun shades(lut: IntArray, scale: Scale): IntArray {
        val steps = if (scale == Scale.TYPED) 64 else 256
        return IntArray(4096) { i ->
            val one = lut[i / 16]
            if (i % 16 == 0 || i / 16 % steps == steps - 1) return@IntArray one
            val next = lut[i / 16 + 1]
            blend(if (one ushr 24 == 0) next and 0xFFFFFF else one, if (next ushr 24 == 0) one and 0xFFFFFF else next, i % 16 * 16)
        }
    }

    /** What [frame] shows on each pixel of [window]. Of a frame that is finer than that, only every so many pixels count. */
    fun sheet(frame: Frame, window: MapWindow, smooth: Boolean, hideWeak: Boolean): Sheet {
        val own = frame.window
        val mask = if (smooth) mask(frame.scale) else 0
        val sheet = Sheet(window, frame.scale, none(frame.scale, hideWeak), smooth && frame.scale != Scale.KNOTS && frame.scale != Scale.STRIKES)
        val finer = window.zoom - own.zoom
        if (mask != 0 && finer > 0) { enlarge(frame, sheet, mask); return sheet.done() }
        // The pixel of the frame that each column and each row comes from.
        val left = if (finer >= 0) -window.leftOf(own) else own.leftOf(window)
        val top = if (finer >= 0) window.y - (own.y shl finer) else (window.y shl -finer) - own.y
        fun lines(count: Int, first: Int, size: Int) = IntArray(count) { i -> (if (finer >= 0) first + i shr finer else first + (i shl -finer) + (1 shl -finer shr 1)).let { if (it in 0 until size) it else -1 } }
        val columns = lines(window.width, left, own.width)
        val rows = lines(window.height, top, own.height)
        val d = frame.data
        val bits = if (frame.scale == Scale.TYPED) 63 else 255
        val empty = empty(frame.scale)
        for (y in rows.indices) {
            val sy = rows[y]
            if (sy < 0) continue
            for (x in columns.indices) {
                val sx = columns[x]
                if (sx < 0) continue
                if (mask != 0) {
                    val v = soft(d, own.width, own.height, sx, sy, mask, empty)
                    if (v != 0) sheet.put(y * window.width + x, v and 0xFFFF, v ushr 16)
                } else {
                    val raw = d[sy * own.width + sx].toInt() and 0xFF
                    if (raw and bits != 0) sheet.put(y * window.width + x, (raw and bits) * 16, if (bits == 63) raw shr 6 else 0)
                }
            }
        }
        return sheet.done()
    }

    /**
     * How strong a pixel is, in sixteenths, averaged over its surroundings, which are weighted 1-2-1 both ways; above
     * that its kind, which comes from the pixel itself. 0 is no echo.
     */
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
        val kind = if (mask == 0xFF) 0 else (if (c != 0) c else maxOf(maxOf(a, b), maxOf(l, r))) shr 6
        return kind shl 16 or sum.coerceIn(16, mask * 16)
    }

    /** Draws a coarse frame with curves in place of its squares: in between lie other strengths, not a mix of two colors. */
    private fun enlarge(frame: Frame, sheet: Sheet, mask: Int) {
        val own = frame.window
        val window = sheet.window
        val times = 1 shl window.zoom - own.zoom
        // Where the window begins in the frame.
        val left = -window.leftOf(own)
        val top = window.y - own.y * times
        val xs = maxOf(0, -left) until minOf(window.width, own.width * times - left)
        val ys = maxOf(0, -top) until minOf(window.height, own.height * times - top)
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
            val v = soft(frame.data, own.width, own.height, x + x0, y + y0, mask, empty)
            if (v == 0) continue
            val i = y * w + x
            there[i] = 1f
            strength[i] = (v and 0xFFFF).toFloat()
            (kinds[v ushr 16] ?: FloatArray(w * h).also { kinds[v ushr 16] = it })[i] = 1f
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
            if (share.none { it >= 0.5f }) continue
            finer.row(strength, fy, fx, sum)
            for (k in shares.indices) finer.row(kinds[present[k]]!!, fy, fx, shares[k])
            val start = y * window.width + xs.first
            for (x in 0 until across) {
                if (share[x] < 0.5f) continue
                var most = 0
                for (k in 1 until shares.size) if (shares[k][x] > shares[most][x]) most = k
                sheet.put(start + x, (sum[x] / share[x]).roundToInt().coerceIn(16, mask * 16), present[most])
            }
        }
    }

    /** Gives [sheet] its colors, or only those [rows] of it. */
    fun paint(sheet: Sheet, shades: IntArray, out: IntArray, rows: IntRange = 0 until sheet.window.height) {
        val w = sheet.window.width
        val s = sheet.strengths
        val kinds = sheet.kinds
        val none = sheet.none
        val base = if (sheet.scale == Scale.TYPED) sheet.kind * 1024 else 0
        for (i in rows.first * w until (rows.last + 1) * w) {
            val v = s[i].toInt()
            out[i] = if (v == none) 0 else shades[if (kinds == null) base + v else kinds[i] * 1024 + v]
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
