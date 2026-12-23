package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.data.RadarColors
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pictures between two real ones. */
class GlideTest {
    private val window = MapWindow(8, 4096, 6144, 192, 160)

    /** Instead of colors: what is there, in sixteenths of a step of the scale. */
    private val plain = IntArray(4096) { it or (0xFF shl 24) }
    private fun IntArray.at(x: Int, y: Int) = this[y * window.width + x] and 0xFFFFFF
    private fun IntArray.dbz(x: Int, y: Int) = (at(x, y) and 1023) / 16.0 * 1.25 - 5

    /** Round, and weaker towards its edge. */
    private fun shower(x: Double, y: Double, wide: Double, dbz: Double, kind: Kind = Kind.RAIN, window: MapWindow = this.window): Frame {
        val times = 1 shl 8 - window.zoom
        return Frame(ByteArray(window.width * window.height) { i ->
            val far = hypot((i % window.width + 0.5) * times - x, (i / window.width + 0.5) * times - y)
            if (far > wide) 0 else Scales.typed(kind, dbz - 25 * far / wide)
        }, window, Scale.TYPED)
    }

    private fun between(a: Frame, b: Frame, t: Float, smooth: Boolean = true, hideWeak: Boolean = true, colors: IntArray = plain, on: MapWindow = window): IntArray {
        val motion = Motion.between(a, b)?.on(on)
        return IntArray(on.width * on.height) { 7 }.also { Glide(Painter.sheet(a, on, smooth, hideWeak), Painter.sheet(b, on, smooth, hideWeak), motion, t).paint(colors, it) }
    }

    /** Where the middle of everything above 20 dBZ lies. */
    private fun IntArray.middle(): Pair<Double, Double> {
        val there = indices.filter { dbz(it % window.width, it / window.width) > 20 }
        assertTrue("there is a shower", there.isNotEmpty())
        return there.map { it % window.width + 0.5 }.average() to there.map { it / window.width + 0.5 }.average()
    }

    @Test fun aShowerIsOnItsWay() {
        val a = shower(60.0, 80.0, 22.0, 50.0)
        val b = shower(84.0, 68.0, 22.0, 50.0)
        val sizes = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { t ->
            val out = between(a, b, t)
            val (x, y) = out.middle()
            assertEquals("at $t", 60 + 24.0 * t, x, 1.5)
            assertEquals("at $t", 80 - 12.0 * t, y, 1.5)
            assertEquals("as strong as it was, at $t", 50.0, out.dbz(x.toInt(), y.toInt()), 3.0)
            out.indices.count { out.dbz(it % window.width, it / window.width) > 20 }.toDouble()
        }
        assertTrue("it neither grows nor shrinks on the way: $sizes", sizes.all { abs(it / sizes[0] - 1) < 0.12 })
    }

    @Test fun atEitherEndItIsTheRealPicture() {
        val a = shower(60.0, 80.0, 22.0, 50.0)
        val b = shower(84.0, 68.0, 22.0, 45.0, Kind.SNOW)
        // Of what cannot be seen the color does not matter.
        fun seen(picture: IntArray) = IntArray(picture.size) { if (picture[it] ushr 24 == 0) 0 else picture[it] }
        for (smooth in listOf(true, false)) for (hideWeak in listOf(true, false)) {
            val lut = RadarPalette.of(RadarColors.VIVID, Scale.TYPED, Tones(-1, -1, -1, true), hideWeak)
            val shades = Painter.shades(lut, Scale.TYPED)
            fun real(f: Frame) = IntArray(window.width * window.height).also { Painter.paint(f, lut, smooth, it) }
            assertArrayEquals("$smooth $hideWeak", seen(real(a)), seen(between(a, b, 0f, smooth, hideWeak, shades)))
            assertArrayEquals("$smooth $hideWeak", seen(real(b)), seen(between(a, b, 1f, smooth, hideWeak, shades)))
        }
    }

    @Test fun nothingComesFromNothing() {
        val a = shower(40.0, 40.0, 14.0, 50.0)
        val b = shower(52.0, 40.0, 14.0, 50.0)
        val none = Frame(ByteArray(window.width * window.height), window, Scale.TYPED)
        for (hideWeak in listOf(true, false)) {
            val shades = Painter.shades(RadarPalette.of(RadarColors.VIVID, Scale.TYPED, Tones(-1, -1, -1, true), hideWeak), Scale.TYPED)
            val out = between(a, b, 0.5f, hideWeak = hideWeak, colors = shades)
            for (y in 0 until window.height) for (x in 0 until window.width) if (hypot(x - 46.0, y - 40.0) > 26) assertEquals("$x $y", 0, out[y * window.width + x] ushr 24)
            assertTrue(out[40 * window.width + 46] ushr 24 > 200)
            assertTrue(between(none, none, 0.5f, hideWeak = hideWeak, colors = shades).all { it ushr 24 == 0 })
        }
    }

    /** What is only on one of the two pictures comes or goes little by little. */
    @Test fun whatIsNewFadesIn() {
        val none = Frame(ByteArray(window.width * window.height), window, Scale.TYPED)
        val new = shower(90.0, 80.0, 20.0, 50.0)
        val strengths = listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f).map { t -> between(none, new, t).dbz(90, 80) }
        assertTrue("$strengths", strengths.zipWithNext().all { (a, b) -> b > a + 5 })
        assertEquals("halfway", 24.0, strengths[2], 4.0)
    }

    /** Along the edge of a cloud of snow there is no rain, and halfway from snow to rain there is no hail. */
    @Test fun snowStaysSnow() {
        val out = between(shower(60.0, 80.0, 24.0, 40.0, Kind.SNOW), shower(76.0, 80.0, 24.0, 40.0, Kind.SNOW), 0.4f)
        val kinds = out.indices.filter { out.dbz(it % window.width, it / window.width) > 3 }.map { (out[it] and 0xFFF) shr 10 }.toSet()
        assertEquals(setOf(Kind.SNOW.ordinal), kinds)
        fun both(x: Double) = shower(x, 80.0, 24.0, 40.0, Kind.SNOW).let { s -> shower(x + 60, 80.0, 24.0, 40.0).let { r -> Frame(ByteArray(s.data.size) { if (s.data[it] != 0.toByte()) s.data[it] else r.data[it] }, window, Scale.TYPED) } }
        val mixed = between(both(50.0), both(62.0), 0.5f)
        assertEquals(Kind.SNOW.ordinal, (mixed.at(56, 80) and 0xFFF) shr 10)
        assertEquals(Kind.RAIN.ordinal, (mixed.at(116, 80) and 0xFFF) shr 10)
        for (x in 0 until window.width) if (mixed.dbz(x, 80) > 3) assertEquals("$x", if (x < 90) Kind.SNOW.ordinal else Kind.RAIN.ordinal, (mixed.at(x, 80) and 0xFFF) shr 10)
    }

    /** Wind towards and away right next to each other is a tornado, not calm; it moves along, but is not mixed. */
    @Test fun windIsNotAveraged() {
        fun wind(x: Int) = Frame(ByteArray(window.width * window.height) { i -> if (abs(i % window.width - x) < 16 && i / window.width in 60..100) Scales.knots(if (i % window.width < x) -60.0 else 60.0) else 0 }, window, Scale.KNOTS)
        for (t in listOf(0.2f, 0.5f, 0.8f)) {
            val out = between(wind(80), wind(92), t)
            assertEquals("at $t", setOf(0, 68 * 16, 188 * 16), out.map { it and 0xFFFFFF }.toSet())
            val turn = (1 until window.width).single { out.at(it - 1, 80) == 68 * 16 && out.at(it, 80) == 188 * 16 }
            assertEquals("at $t", 80 + 12.0 * t, turn.toDouble(), 2.0)
        }
        val squares = between(shower(60.0, 80.0, 22.0, 50.0), shower(84.0, 68.0, 22.0, 50.0), 0.4f, smooth = false)
        assertTrue("whoever wants to see the pixels sees them", squares.all { it and 15 == 0 })
        assertEquals(60 + 24 * 0.4, squares.middle().first, 2.0)
    }

    /** From the last measured picture to the first of the forecast, which has fewer pixels. */
    @Test fun fromFineToCoarse() {
        val coarse = MapWindow(6, 1024 - 8, 1536 - 8, 64, 56)
        val fine = shower(60.0, 80.0, 24.0, 50.0)
        val rough = Frame(ByteArray(coarse.width * coarse.height) { i ->
            val far = hypot((i % coarse.width + 0.5 - 8) * 4 - 76, (i / coarse.width + 0.5 - 8) * 4 - 88)
            if (far > 24) 0 else Scales.typed(Kind.RAIN, 50 - 25 * far / 24)
        }, coarse, Scale.TYPED)
        for ((t, x, y) in listOf(Triple(0f, 60.0, 80.0), Triple(0.5f, 68.0, 84.0), Triple(1f, 76.0, 88.0))) {
            val (mx, my) = between(fine, rough, t).middle()
            assertEquals("at $t", x, mx, 2.0)
            assertEquals("at $t", y, my, 2.0)
        }
    }

    /** Rows can be painted by several at once. */
    @Test fun inParts() {
        val a = Painter.sheet(shower(60.0, 80.0, 22.0, 50.0), window, true, true)
        val b = Painter.sheet(shower(84.0, 68.0, 22.0, 50.0), window, true, true)
        val m = Motion.between(shower(60.0, 80.0, 22.0, 50.0), shower(84.0, 68.0, 22.0, 50.0))
        val glide = Glide(a, b, m, 0.3f)
        val whole = IntArray(window.width * window.height).also { glide.paint(plain, it) }
        val parts = IntArray(window.width * window.height) { 7 }
        for (rows in listOf(0 until 37, 37 until 96, 96 until 160)) glide.paint(plain, parts, rows)
        assertArrayEquals(whole, parts)
    }
}
