package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.roundToInt

/** What falls. */
enum class Kind(val label: String) { RAIN("Rain"), SNOW("Snow"), ICE("Freezing rain"), SLEET("Sleet") }

/** What the byte of a pixel stands for. 0 is always "nothing here". */
enum class Scale {
    /** Strength of the echo. */
    DBZ,

    /** Strength of the echo and what falls. */
    TYPED,

    /** Wind along the beam: away from the station is positive. */
    KNOTS,

    /** Height of the echo's top, in thousands of feet. */
    KFT,

    /** Brightness of clouds, and of moist air. */
    CLOUDS, VAPOR,

    /** Lightning, in the steps of its legend. */
    STRIKES,
}

object Scales {
    fun dbz(value: Double): Byte = (1 + ((value + 32) * 2).roundToInt()).coerceIn(1, 255).toByte()
    fun dbzAt(raw: Int): Double = -32 + (raw - 1) * 0.5

    fun typed(kind: Kind, dbz: Double): Byte = (kind.ordinal * 64 + ((dbz + 5) / 1.25).roundToInt().coerceIn(1, 63)).toByte()
    fun typedDbzAt(raw: Int): Double = (raw and 63) * 1.25 - 5
    fun kindAt(raw: Int): Kind = Kind.entries[raw shr 6]

    fun knots(value: Double): Byte = (value.roundToInt() + 128).coerceIn(1, 255).toByte()
    fun knotsAt(raw: Int): Double = raw - 128.0

    fun top(kft: Double): Byte = (kft * 3).roundToInt().coerceIn(1, 255).toByte()
    fun topAt(raw: Int): Double = raw / 3.0

    /** The knots that pixel [x] of NOAA's velocity legend stands for: 21.6 pixels for ten knots, with a gap in the middle for calm. */
    fun velocityAt(x: Double): Double = if (x < 259.6) (x - 259.6) / 2.15 else if (x < 282) 0.0 else (x - 282) / 2.17
}

/** Turns the colors of a service's pictures back into what they stand for: the value of the most similar one. */
class ColorKey(private val colors: IntArray, private val values: ByteArray, /** Fainter than this is nothing. */ private val faintest: Int = 128) {
    init { require(colors.size == values.size) }

    /** Pictures have few colors, so what was found once is kept: a color, and its value in the lowest byte. */
    private val known = java.util.concurrent.atomic.AtomicLongArray(1 shl 12)

    fun read(argb: Int): Byte {
        if (argb ushr 24 < faintest) return 0
        val slot = (argb * -0x61c88647) ushr 20
        val entry = known.get(slot)
        if (entry ushr 9 == (argb.toLong() and 0xFFFFFFFFL) && entry and 256L != 0L) return entry.toByte()
        val value = values[nearest(argb)]
        known.set(slot, (argb.toLong() and 0xFFFFFFFFL shl 9) or 256L or (value.toLong() and 0xFF))
        return value
    }

    fun read(pixels: IntArray): ByteArray = ByteArray(pixels.size) { read(pixels[it]) }

    fun colorOf(raw: Int): Int = colors[values.indexOfFirst { it.toInt() and 0xFF == raw }] and 0xFFFFFF

    private fun nearest(argb: Int): Int {
        var best = 0
        var least = Int.MAX_VALUE
        for (i in colors.indices) {
            val c = colors[i]
            val a = (c ushr 24) - (argb ushr 24)
            val r = (c shr 16 and 255) - (argb shr 16 and 255)
            val g = (c shr 8 and 255) - (argb shr 8 and 255)
            val b = (c and 255) - (argb and 255)
            val d = r * r + g * g + b * b + if (faintest < 128) a * a else 0
            if (d < least) { least = d; best = i }
        }
        return best
    }
}

/** One key for each service. */
object Keys {
    private fun rgb(table: String) = table.chunked(6).map { (0xFF000000 or it.toLong(16)).toInt() }
    private fun rgba(table: String) = table.chunked(8).map { it.toLong(16).let { v -> ((v and 0xFF shl 24) or (v shr 8)).toInt() } }
    private fun key(vararg parts: Pair<List<Int>, (Int) -> Byte>, faintest: Int = 128) =
        ColorKey(parts.flatMap { it.first }.toIntArray(), parts.flatMap { (colors, value) -> colors.indices.map(value) }.toByteArray(), faintest)

    val iem by lazy { key(rgb(Legends.IEM_DBZ) to { (it + 1).toByte() }) }
    val noaa by lazy { key(rgb(Legends.NOAA_DBZ) to { Scales.dbz(-30 + 0.5 * it) }) }

    /** With the purple for "range folded, cannot be told", which stands for nothing. */
    val velocity by lazy { key(rgb(Legends.NOAA_VELOCITY) to { Scales.knots(Scales.velocityAt(24.0 + 2 * it)) }, listOf(0xFFFE00FE.toInt()) to { 0 }) }
    val tops by lazy { key(rgb(Legends.NOAA_TOPS) to { Scales.top(it * 0.5) }) }
    val hrrrType by lazy {
        key(
            rgb(Legends.HRRR_RAIN) to { Scales.typed(Kind.RAIN, it * 2.5) }, rgb(Legends.HRRR_SNOW) to { Scales.typed(Kind.SNOW, it * 2.5) },
            rgb(Legends.HRRR_FREEZING) to { Scales.typed(Kind.ICE, it * 2.5) }, rgb(Legends.HRRR_SLEET) to { Scales.typed(Kind.SLEET, it * 2.5) },
        )
    }

    /** Gray is snow; every other class (warm, cool and tropical, showers, hail) is rain. */
    val noaaType by lazy { ColorKey(intArrayOf(0x0450A4, 0xC8C8C8, 0xFF3232, 0x960096, 0x6EFFFF, 0x00F900, 0x009700).map { it or (0xFF shl 24) }.toIntArray(), byteArrayOf(1, 2, 1, 1, 1, 1, 1)) }
    val rainViewer by lazy { key(rgba(Legends.RAINVIEWER_RAIN) to { Scales.typed(Kind.RAIN, -10.0 + it) }, rgba(Legends.RAINVIEWER_SNOW) to { Scales.typed(Kind.SNOW, -10.0 + it) }, faintest = 24) }
    val gray by lazy { ColorKey(IntArray(256) { (0xFF shl 24) or it * 0x010101 }, ByteArray(256) { it.coerceAtLeast(1).toByte() }) }
    val strikes by lazy { key(rgb(Legends.LIGHTNING) to { (it + 1).toByte() }) }
}

/** Where it rains and where it snows, as the radar network works it out. */
object TypeMap {
    const val RAIN: Byte = 1
    const val SNOW: Byte = 2
    private const val CELL = 8

    /**
     * Joins an echo picture (as [Scale.DBZ]) with one of what falls, which is coarser by a power of two, into
     * [Scale.TYPED]. The type is known only where something reaches the ground; elsewhere the nearest known one counts,
     * and rain without any.
     */
    fun merge(dbz: ByteArray, width: Int, height: Int, types: ByteArray, typeWidth: Int, typeHeight: Int): ByteArray {
        val cw = (typeWidth + CELL - 1) / CELL
        val ch = (typeHeight + CELL - 1) / CELL
        // For each cell, how much more snow than rain there is; 0 is unknown.
        val lean = IntArray(cw * ch)
        for (y in 0 until typeHeight) for (x in 0 until typeWidth) when (types[y * typeWidth + x]) { SNOW -> lean[y / CELL * cw + x / CELL]++; RAIN -> lean[y / CELL * cw + x / CELL]--; else -> {} }
        var cells = IntArray(lean.size) { Integer.signum(lean[it]) }
        for (pass in 0 until 12) {
            if (cells.none { it == 0 } || cells.all { it == 0 }) break
            val next = cells.copyOf()
            for (y in 0 until ch) for (x in 0 until cw) if (cells[y * cw + x] == 0) {
                var sum = 0
                for (dy in -1..1) for (dx in -1..1) if (y + dy in 0 until ch && x + dx in 0 until cw) sum += cells[(y + dy) * cw + x + dx]
                next[y * cw + x] = Integer.signum(sum)
            }
            cells = next
        }
        // 1 for snow, -1 for rain; where both meet, the line is drawn where a curve through these goes through 0.
        val side = FloatArray(types.size) { i ->
            val type = types[i].toInt()
            val snows = if (type != 0) type == SNOW.toInt() else cells[i / typeWidth / CELL * cw + i % typeWidth / CELL] > 0
            if (snows) 1f else -1f
        }
        val finer = if (side.any { it != side[0] }) Finer(typeWidth, typeHeight, width / typeWidth) else null
        val line = FloatArray(width) { side[0] }
        // The strengths of a kind lie 64 apart, so one table for each is enough.
        val rain = ByteArray(256) { if (it == 0) 0 else Scales.typed(Kind.RAIN, Scales.dbzAt(it)) }
        val snow = ByteArray(256) { if (it == 0) 0 else Scales.typed(Kind.SNOW, Scales.dbzAt(it)) }
        val out = ByteArray(dbz.size)
        for (y in 0 until height) {
            finer?.row(side, y, 0, line)
            for (x in 0 until width) {
                val raw = dbz[y * width + x].toInt() and 0xFF
                if (raw != 0) out[y * width + x] = (if (line[x] > 0) snow else rain)[raw]
            }
        }
        return out
    }
}

/** A decoded picture. */
class Pixels(val width: Int, val height: Int, val argb: IntArray) {
    companion object {
        /** Null for anything that is not a whole picture, such as an error message with status 200. */
        fun decode(bytes: ByteArray): Pixels? {
            if (bytes.size < 40 || bytes[0] != 0x89.toByte() || bytes[1] != 'P'.code.toByte()) return null
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val argb = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return Pixels(bitmap.width, bitmap.height, argb).also { bitmap.recycle() }
        }
    }
}
