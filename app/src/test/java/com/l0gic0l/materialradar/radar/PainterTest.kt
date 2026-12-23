package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.RadarColors
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pictures that are coarser than the map, such as the forecast. */
class PainterTest {
    /** Shows the strength itself instead of a color. */
    private val plain = IntArray(256) { it shl 24 }
    private val coarse = MapWindow(6, 1024, 1536, 16, 12)
    private val fine = MapWindow(8, 4096, 6144, 64, 48)

    private fun paint(frame: Frame, window: MapWindow, lut: IntArray = plain) = IntArray(window.width * window.height).also { Painter.paint(frame, lut, smooth = true, it, window) }
    private fun frame(scale: Scale = Scale.DBZ, at: (Int, Int) -> Byte) = Frame(ByteArray(16 * 12) { at(it % 16, it / 16) }, coarse, scale)
    private fun IntArray.at(x: Int, y: Int, width: Int = 64) = this[y * width + x] ushr 24

    /** Between green and red there is yellow, not brown. */
    @Test fun strengthIsBlendedNotColor() {
        val out = paint(frame { x, _ -> Scales.dbz(if (x < 8) 20.0 else 60.0) }, fine)
        val row = (0 until 64).map { Scales.dbzAt(out.at(it, 24)) }
        assertEquals(20.0, row.first(), 0.5)
        assertEquals(60.0, row.last(), 0.5)
        assertTrue("$row", row.zipWithNext().all { (a, b) -> b >= a && b - a < 6 })
        val lut = RadarPalette.of(RadarColors.VIVID, Scale.DBZ, Tones(-1, -1, -1, true), true)
        val middle = paint(frame { x, _ -> Scales.dbz(if (x < 8) 20.0 else 60.0) }, fine, lut)[24 * 64 + 32]
        assertTrue("yellow at 40 dBZ, not ${Integer.toHexString(middle)}", (middle shr 16 and 255) > 200 && (middle shr 8 and 255) > 190 && (middle and 255) < 90)
    }

    @Test fun nothingMovesOrGrows() {
        val out = paint(frame { x, y -> if (x in 4..9 && y in 3..8) Scales.dbz(40.0) else 0 }, fine)
        val there = (0 until 48).flatMap { y -> (0 until 64).filter { x -> out.at(x, y) != 0 }.map { it to y } }
        assertTrue("${there.minOf { it.first }}..${there.maxOf { it.first }}", there.minOf { it.first } in 15..18 && there.maxOf { it.first } in 37..40)
        assertTrue(there.minOf { it.second } in 11..14 && there.maxOf { it.second } in 33..36)
        assertEquals(40.0, Scales.dbzAt(out.at(28, 24)), 0.6)
    }

    /** Half snow and half rain is not hail. */
    @Test fun kindsMeetInALineAndDoNotMix() {
        val kinds = IntArray(256) { it shl 24 }
        val out = paint(frame(Scale.TYPED) { x, y -> Scales.typed(if (x + y < 12) Kind.SNOW else Kind.RAIN, 30.0) }, fine, kinds)
        val found = (0 until 48).flatMap { y -> (0 until 64).map { x -> Triple(x, y, Scales.kindAt(out.at(x, y))) } }
        assertEquals(setOf(Kind.SNOW, Kind.RAIN), found.map { it.third }.toSet())
        // The border runs through the picture at an angle; in squares it would be a staircase.
        for (y in 8 until 40) {
            val border = (0 until 64).first { x -> Scales.kindAt(out.at(x, y)) == Kind.RAIN }
            assertEquals("row $y", 49.0 - y, border.toDouble(), 1.1)
        }
        assertTrue(found.all { (x, y, _) -> Scales.typedDbzAt(out.at(x, y)) in 28.0..32.0 })
    }

    @Test fun onlyWhatIsAskedFor() {
        val f = frame { x, y -> Scales.dbz(10.0 + 3 * x - 2 * y) }
        val all = paint(f, fine)
        val part = MapWindow(8, 4096 + 13, 6144 + 6, 20, 30)
        assertArrayEquals(IntArray(20 * 30) { all[(it / 20 + 6) * 64 + it % 20 + 13] }, paint(f, part))
        // Partly beside the picture: nothing is known there.
        val beside = paint(f, MapWindow(8, 4096 - 10, 6144 - 4, 40, 20))
        for (y in 0 until 20) for (x in 0 until 40) assertEquals("$x $y", x >= 10 && y >= 4, beside.at(x, y, 40) != 0)
        assertTrue(paint(f, MapWindow(8, 9000, 9000, 16, 16)).all { it == 0 })
    }

    /** Around the date line the same place has two numbers. */
    @Test fun acrossTheDateLine() {
        val world = 256 shl 6
        val f = Frame(ByteArray(16 * 12) { Scales.dbz(30.0) }, MapWindow(6, -8, 1536, 16, 12), Scale.DBZ)
        assertTrue(paint(f, MapWindow(8, world * 4 - 32, 6144, 64, 48)).all { it ushr 24 != 0 })
    }

    @Test fun aPixelForEachDpWhereverTheDataIsCoarser() {
        val view = Viewport(LatLon(40.0, -90.0), 7.0, 411f, 800f)
        val own = MapWindow.around(view, 3..6, 256)
        val rain = Frame(ByteArray(0), own, Scale.TYPED)
        val window = Painter.window(rain, view, smooth = true)
        assertEquals(8, window.zoom)
        assertTrue(window.covers(view) && window.width * window.height <= MapWindow.MOST_PIXELS * 1.2)
        assertSame("squares, for whoever wants to see them", own, Painter.window(rain, view, smooth = false))
        assertSame("wind towards and away side by side is not calm in between", own, Painter.window(Frame(ByteArray(0), own, Scale.KNOTS), view, smooth = true))
        val near = MapWindow.around(view, 3..8, 64)
        assertSame("fine enough already", near, Painter.window(Frame(ByteArray(0), near, Scale.TYPED), view, smooth = true))
    }
}
