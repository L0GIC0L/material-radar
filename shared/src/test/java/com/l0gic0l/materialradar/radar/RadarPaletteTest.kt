package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.data.RadarColors
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarPaletteTest {
    private val tones = Tones(0xFF6750A4.toInt(), 0xFF7D5260.toInt(), 0xFFB3261E.toInt(), dark = true)
    private fun palette(c: RadarColors, scale: Scale = Scale.TYPED, hideWeak: Boolean = true) = RadarPalette.of(c, scale, tones, hideWeak)
    private fun Int.alpha() = this ushr 24
    private fun apart(a: Int, b: Int) = (0..2).sumOf { abs((a shr (8 * it) and 255) - (b shr (8 * it) and 255)) }

    @Test fun nothingStaysClear() {
        for (c in RadarColors.entries) for (s in Scale.entries) assertEquals("$c $s", 0, palette(c, s)[0].alpha())
    }

    @Test fun strongerIsNeverFainter() {
        for (c in RadarColors.entries) for (kind in Kind.entries) {
            val alphas = (1..63).map { palette(c)[kind.ordinal * 64 + it].alpha() }
            assertTrue("$c $kind", alphas.zipWithNext().all { (a, b) -> b >= a })
            assertTrue(alphas.last() == 255)
        }
    }

    @Test fun weakEchoesCanBeHidden() {
        for (c in RadarColors.entries) {
            assertEquals(0, palette(c)[Scales.typed(Kind.RAIN, 4.0).toInt() and 0xFF].alpha())
            assertTrue(palette(c, hideWeak = false)[Scales.typed(Kind.RAIN, 8.0).toInt() and 0xFF].alpha() > 0)
            assertTrue(palette(c)[Scales.typed(Kind.RAIN, 20.0).toInt() and 0xFF].alpha() > 150)
        }
    }

    @Test fun everyScaleTellsStrengthsAndKindsApart() {
        for (c in RadarColors.entries) {
            val p = palette(c)
            fun at(kind: Kind, dbz: Double) = p[Scales.typed(kind, dbz).toInt() and 0xFF]
            assertTrue("$c", apart(at(Kind.RAIN, 20.0), at(Kind.RAIN, 35.0)) > 60 && apart(at(Kind.RAIN, 35.0), at(Kind.RAIN, 55.0)) > 60)
            if (c != RadarColors.GRAY) assertTrue("$c", apart(at(Kind.RAIN, 30.0), at(Kind.SNOW, 30.0)) > 60)
        }
        assertEquals(RadarColors.entries.size, RadarColors.entries.map { palette(it).toList() }.distinct().size)
    }

    @Test fun plainAndTypedRainLookTheSame() {
        for (c in RadarColors.entries) for (dbz in listOf(20.0, 30.0, 45.0, 60.0)) {
            val a = palette(c, Scale.DBZ)[Scales.dbz(dbz).toInt() and 0xFF]
            val b = palette(c, Scale.TYPED)[Scales.typed(Kind.RAIN, dbz).toInt() and 0xFF]
            assertTrue("$c $dbz ${Integer.toHexString(a)} ${Integer.toHexString(b)}", apart(a, b) < 40)
        }
    }

    @Test fun paintingWithoutSmoothingIsALookup() {
        val lut = palette(RadarColors.CLASSIC, Scale.DBZ)
        val data = ByteArray(16) { (it * 12).toByte() }
        val out = IntArray(16)
        Painter.paint(Frame(data, MapWindow(3, 0, 0, 4, 4), Scale.DBZ), lut, smooth = false, out)
        assertArrayEquals(IntArray(16) { lut[it * 12] }, out)
    }

    @Test fun smoothingFillsHolesAndRoundsSpikes() {
        val lut = IntArray(256) { it shl 24 }
        val forty = Scales.dbz(40.0)
        val full = ByteArray(25) { forty }.also { it[12] = 0 }
        val out = IntArray(25)
        Painter.paint(Frame(full, MapWindow(3, 0, 0, 5, 5), Scale.DBZ), lut, smooth = true, out)
        assertTrue(out[12] ushr 24 > 80)
        // A lone pixel is noise; it gets weaker and does not grow.
        val lone = ByteArray(25).also { it[12] = forty }
        Painter.paint(Frame(lone, MapWindow(3, 0, 0, 5, 5), Scale.DBZ), lut, smooth = true, out)
        assertTrue(Scales.dbzAt(out[12] ushr 24) < 12)
        assertEquals(0, out[0])
        // Smoothing never turns rain into snow.
        val typed = ByteArray(25) { Scales.typed(Kind.RAIN, 40.0) }.also { it[12] = 0 }
        val kinds = IntArray(256) { it }
        Painter.paint(Frame(typed, MapWindow(3, 0, 0, 5, 5), Scale.TYPED), kinds, smooth = true, out)
        assertTrue(out.filter { it != 0 }.all { Scales.kindAt(it) == Kind.RAIN })
    }
}
