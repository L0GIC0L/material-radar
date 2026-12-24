package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.data.RadarColors.CLASSIC
import com.l0gic0l.materialradar.data.RadarColors.CLEAR
import com.l0gic0l.materialradar.data.RadarColors.GRAY
import com.l0gic0l.materialradar.data.RadarColors.OCEAN
import com.l0gic0l.materialradar.data.RadarColors.THEME
import com.l0gic0l.materialradar.data.RadarColors.VIVID
import kotlin.math.roundToInt

/** The colors of the app that a scale can be made of. */
data class Tones(val primary: Int, val tertiary: Int, val error: Int, val dark: Boolean)

/** Colors for what a pixel stands for. */
object RadarPalette {
    /** Colors at given values, blended in between, or held until the next in [steps]. */
    private class Ramp(private val steps: Boolean, vararg stops: Pair<Double, Long>) {
        private val at = stops.map { it.first }.toDoubleArray()
        private val colors = stops.map { (0xFF000000 or it.second).toInt() }.toIntArray()

        fun of(value: Double): Int {
            val i = at.indexOfLast { it <= value }
            return when {
                i < 0 -> colors.first()
                steps || i == at.lastIndex -> colors[i]
                else -> blend(colors[i], colors[i + 1], (value - at[i]) / (at[i + 1] - at[i]))
            }
        }
    }

    /** The color of a [kind] of precipitation at [dbz], without its transparency. */
    fun color(colors: RadarColors, tones: Tones, kind: Kind, dbz: Double): Int = ramp(colors, tones, kind).of(dbz)

    /** What each value of a pixel looks like, from a palette of the person's choice. */
    fun of(colors: RadarColors, scale: Scale, tones: Tones, hideWeak: Boolean): IntArray {
        fun table(value: (Int) -> Int) = IntArray(256) { if (it == 0) 0 else value(it) }
        return when (scale) {
            Scale.DBZ -> ramp(colors, tones, Kind.RAIN).let { r -> table { i -> Scales.dbzAt(i).let { r.of(it) fadedTo strength(it, hideWeak, false) } } }
            Scale.TYPED -> Kind.entries.map { ramp(colors, tones, it) }.let { ramps ->
                IntArray(256) { i -> if (i and 63 == 0) 0 else Scales.typedDbzAt(i).let { ramps[i shr 6].of(it) fadedTo strength(it, hideWeak, i shr 6 != 0) } }
            }
            Scale.KNOTS -> velocity(colors).let { r -> table { i -> r.of(Scales.knotsAt(i)) } }
            Scale.KFT -> TOPS.let { r -> table { i -> Scales.topAt(i).let { r.of(it) fadedTo ((it - if (hideWeak) 4 else 0) / 14).coerceIn(0.0, 1.0) } } }
            // Clouds are white on a dark map and shadows on a light one; the clear sky in between is left out.
            Scale.CLOUDS -> table { i -> (if (tones.dark) blend(0xFF9FB4CC.toInt(), WHITE, (i - 90) / 130.0) else blend(0xFF8494A8.toInt(), 0xFF46566B.toInt(), (i - 110) / 120.0)) fadedTo (((i - 92) / 118.0).coerceIn(0.0, 1.0) * 0.92) }
            Scale.VAPOR -> Ramp(false, 0.0 to 0xB5651D, 70.0 to 0x7A4A21, 110.0 to 0x3A4657, 150.0 to 0x5FA8C9, 200.0 to 0xDFF6F2, 255.0 to 0xFFFFFF).let { r -> table { i -> r.of(i.toDouble()) fadedTo 0.72 } }
            Scale.STRIKES -> STRIKES.let { r -> table { i -> r.of(i.toDouble()) } }
        }
    }

    /** How opaque an echo is: weak ones are drizzle that never lands, insects and noise. */
    private fun strength(dbz: Double, hideWeak: Boolean, frozen: Boolean): Double {
        // Snow is a weak echo even when it falls thickly.
        val from = when { !hideWeak -> -8.0; frozen -> 3.0; else -> 7.0 }
        val full = when { !hideWeak -> 25.0; frozen -> 18.0; else -> 24.0 }
        return ((dbz - from) / (full - from)).coerceIn(0.0, 1.0).let { if (it <= 0) 0.0 else 0.28 + 0.72 * it }
    }

    private fun ramp(colors: RadarColors, t: Tones, kind: Kind): Ramp = when (kind) {
        Kind.RAIN -> when (colors) {
            VIVID -> Ramp(false, 5.0 to 0x8FE3CF, 15.0 to 0x4FD69C, 25.0 to 0x1FB65F, 33.0 to 0x0E8F48, 36.0 to 0xB9DB2C, 41.0 to 0xFFDD33, 46.0 to 0xFFA024, 51.0 to 0xF4511E, 56.0 to 0xD3123A, 62.0 to 0xB3109A, 70.0 to 0x7C2FE0, 76.0 to 0xF3E4FF)
            CLASSIC -> Ramp(
                true, 5.0 to 0x04E9E7, 10.0 to 0x019FF4, 15.0 to 0x0300F4, 20.0 to 0x02FD02, 25.0 to 0x01C501, 30.0 to 0x008E00, 35.0 to 0xFDF802, 40.0 to 0xE5BC00,
                45.0 to 0xFD9500, 50.0 to 0xFD0000, 55.0 to 0xD40000, 60.0 to 0xBC0000, 65.0 to 0xF800FD, 70.0 to 0x9854C6, 75.0 to 0xFDFDFD,
            )
            THEME -> Ramp(false, 10.0 to t.primary.light(0.45), 28.0 to t.primary.long(), 42.0 to t.tertiary.long(), 54.0 to t.error.long(), 66.0 to if (t.dark) 0xFFFFFF else 0x2A0008)
            OCEAN -> if (t.dark) Ramp(false, 8.0 to 0x1C5D8C, 22.0 to 0x2E8FD0, 35.0 to 0x45C8EA, 47.0 to 0x9CF0F0, 58.0 to 0xFFFFFF) else Ramp(false, 8.0 to 0x9ED8EE, 22.0 to 0x4FAFDA, 35.0 to 0x1E7DBA, 47.0 to 0x0B478E, 58.0 to 0x051A44)
            CLEAR -> if (t.dark) Ramp(false, 8.0 to 0x46327E, 20.0 to 0x365C8D, 32.0 to 0x1F958B, 42.0 to 0x5EC962, 50.0 to 0xFDE725, 62.0 to 0xFFFFFF) else Ramp(false, 8.0 to 0xE9D94A, 20.0 to 0x8CCB57, 32.0 to 0x27A083, 42.0 to 0x2F6C8E, 50.0 to 0x443983, 62.0 to 0x26003A)
            GRAY -> if (t.dark) Ramp(false, 8.0 to 0x5A5F66, 35.0 to 0xAEB4BC, 58.0 to 0xFFFFFF) else Ramp(false, 8.0 to 0xB4B8BE, 35.0 to 0x6C7076, 58.0 to 0x101214)
        }
        Kind.SNOW -> when (colors) {
            CLASSIC -> Ramp(true, 0.0 to 0xD5E6FF, 10.0 to 0xA9CCFF, 15.0 to 0x7FB0FF, 20.0 to 0x5792FF, 25.0 to 0x3274F5, 30.0 to 0x1C57DB, 35.0 to 0x103EB4, 40.0 to 0x0A2A8A, 50.0 to 0x3A1C8A)
            CLEAR, GRAY -> if (t.dark) Ramp(false, 5.0 to 0x8A97A8, 25.0 to 0xC9D6E6, 45.0 to 0xF4F8FF) else Ramp(false, 5.0 to 0xC2CCDA, 25.0 to 0x8E9DB4, 45.0 to 0x45536B)
            THEME -> if (t.dark) Ramp(false, 5.0 to 0xB9C9D8, 30.0 to 0xE9F3FB, 50.0 to 0xFFFFFF) else Ramp(false, 5.0 to 0xB4C4D4, 30.0 to 0x6E8093, 50.0 to 0x2E3B49)
            OCEAN -> if (t.dark) Ramp(false, 5.0 to 0x9A8FD6, 28.0 to 0xCDC3FF, 48.0 to 0xF3EFFF) else Ramp(false, 5.0 to 0xCFC6F5, 28.0 to 0x8C7DD8, 48.0 to 0x45308F)
            VIVID -> Ramp(false, 5.0 to 0xCDEBFF, 15.0 to 0x8CCDFF, 25.0 to 0x4A9DFF, 33.0 to 0x3270F5, 42.0 to 0x4C49E6, 52.0 to 0x8A63F2, 62.0 to 0xE2D3FF)
        }
        Kind.ICE -> if (colors == GRAY) ramp(GRAY, t, Kind.SNOW) else Ramp(colors == CLASSIC, 0.0 to 0xFFC3DC, 15.0 to 0xFF8FBE, 25.0 to 0xFB5C9B, 35.0 to 0xE02A78, 45.0 to 0xAE1159, 55.0 to 0x7A0540)
        Kind.SLEET -> if (colors == GRAY) ramp(GRAY, t, Kind.SNOW) else Ramp(colors == CLASSIC, 0.0 to 0xE4CBFF, 15.0 to 0xCB9BFF, 25.0 to 0xAE6CF7, 35.0 to 0x8B44DE, 45.0 to 0x6A26B4, 55.0 to 0x481285)
    }

    /** Towards the station is cold, away is warm, as on every weather radar; blue and orange where green and red would not be told apart. */
    private fun velocity(colors: RadarColors) = when (colors) {
        CLEAR, OCEAN, GRAY -> Ramp(false, -100.0 to 0xC8F4FF, -60.0 to 0x5CC8F5, -30.0 to 0x1F86D6, -8.0 to 0x1C4470, 0.0 to 0x74777D, 8.0 to 0x6B3A12, 30.0 to 0xD96A12, 60.0 to 0xFFB04A, 100.0 to 0xFFEFC9)
        else -> Ramp(false, -100.0 to 0xE6D8FF, -64.0 to 0x3AC6F0, -40.0 to 0x5CF08A, -20.0 to 0x12B84A, -5.0 to 0x0E5A2C, 0.0 to 0x74777D, 5.0 to 0x6E1518, 20.0 to 0xD11A22, 40.0 to 0xFF6A5C, 64.0 to 0xFFC05A, 100.0 to 0xFFF6C8)
    }

    private val TOPS = Ramp(false, 0.0 to 0x4A3C8C, 15.0 to 0x6C4FC0, 25.0 to 0xB14AB8, 35.0 to 0xF0607C, 45.0 to 0xFFA24A, 55.0 to 0xFFE45E, 65.0 to 0xFFFFFF)
    private val STRIKES = Ramp(false, 1.0 to 0xFFF6B0, 4.0 to 0xFFE03A, 7.0 to 0xFFB300, 10.0 to 0xFF6D00, 13.0 to 0xFF2D78, 17.0 to 0xFFFFFF)
    private const val WHITE = -1

    private fun Int.long(): Long = toLong() and 0xFFFFFF
    private fun Int.light(share: Double): Long = blend(this, WHITE, share).long()
    private infix fun Int.fadedTo(alpha: Double): Int = (this and 0xFFFFFF) or ((alpha * 255).roundToInt() shl 24)

    fun blend(a: Int, b: Int, share: Double): Int {
        val f = share.coerceIn(0.0, 1.0)
        fun part(shift: Int) = ((a ushr shift and 255) * (1 - f) + (b ushr shift and 255) * f).roundToInt() shl shift
        return part(24) or part(16) or part(8) or part(0)
    }
}
