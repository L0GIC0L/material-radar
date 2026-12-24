package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.Fixtures
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picture of one station, laid into the mosaic of all of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class InlayTest {
    private val side = 64

    /** The station has [side] pixels each way, the mosaic half as many. */
    private fun near(dbz: (Int, Int) -> Double?) = ByteArray(side * side) { i -> dbz(i % side, i / side)?.let(Scales::dbz) ?: 0 }
    private fun wide(dbz: (Int, Int) -> Double?) = ByteArray(side * side / 4) { i -> dbz(i % (side / 2), i / (side / 2))?.let(Scales::dbz) ?: 0 }
    private fun lay(near: ByteArray?, wide: ByteArray) = Inlay.lay(near, wide, side, side, 2)
    private fun ByteArray.dbz(x: Int, y: Int): Double? = this[y * side + x].toInt().and(0xFF).let { if (it == 0) null else Scales.dbzAt(it) }

    /** A fine pattern of showers, 25 and 35 dBZ in turn, which the mosaic only knows as 30. */
    @Test fun whereBothAgreeTheStationIsShown() {
        val station = near { x, y -> if ((x / 2 + y / 2) % 2 == 0) 25.0 else 35.0 }
        assertArrayEquals(station, lay(station, wide { _, _ -> 30.0 }))
    }

    /** Right above itself a station sees nothing, and where the wind stands still along its beam it takes the rain for ground. */
    @Test fun aGapOfTheStationIsFilled() {
        val station = near { x, _ -> if (x in 24..39) null else 30.0 }
        val out = lay(station, wide { _, _ -> 30.0 })
        for (y in 0 until side) for (x in 0 until side) assertEquals("$x $y", 30.0, out.dbz(x, y) ?: 0.0, if (x in 22..41) 9.0 else 0.6)
        assertEquals("in the middle of it only the mosaic counts", 30.0, out.dbz(32, 32)!!, 0.6)
    }

    /** Birds, insects and the ground: the mosaic has been cleaned of them. */
    @Test fun echoesTheMosaicDoesNotKnowAreLeftOut() {
        val out = lay(near { x, _ -> if (x < 20) 20.0 else null }, wide { x, _ -> if (x > 24) 30.0 else null })
        for (y in 0 until side) for (x in 0 until 40) assertEquals("$x $y", null, out.dbz(x, y))
    }

    /** A wind farm, or hail that shines too brightly: far stronger than what all the others see. */
    @Test fun farTooStrongIsNotBelieved() {
        val out = lay(near { x, _ -> if (x in 16..47) 60.0 else 25.0 }, wide { _, _ -> 25.0 })
        assertEquals(25.0, out.dbz(32, 32)!!, 0.6)
    }

    @Test fun withoutTheStationTheMosaicIsAllThereIs() {
        val out = lay(null, wide { x, _ -> if (x in 8..23) 35.0 else null })
        assertEquals(35.0, out.dbz(32, 32)!!, 0.6)
        assertEquals(null, out.dbz(4, 32))
        val shown = (0 until side).filter { out.dbz(it, 32) != null }
        assertTrue("$shown", shown.first() in 13..16 && shown.last() in 47..50)
    }

    /** At the level where both have the same pixels nothing has to be stretched. */
    @Test fun pixelForPixel() {
        val station = ByteArray(32 * 32) { Scales.dbz(if (it % 2 == 0) 28.0 else 32.0) }
        assertArrayEquals(station, Inlay.lay(station, ByteArray(32 * 32) { Scales.dbz(30.0) }, 32, 32, 1))
        val rain = ByteArray(32 * 32) { Scales.dbz(20.0 + it % 32 / 2) }
        assertArrayEquals(rain, Inlay.lay(null, rain, 32, 32, 1))
    }

    /** What a station takes for a tower or a hill is missing in each of its scans, in the midst of a storm. */
    @Test fun aSpotCutOutOfAStormIsFilled() {
        val out = lay(near { x, y -> if (x in 30..33 && y in 29..32) null else 36.0 }, wide { _, _ -> 33.0 })
        for (y in 0 until side) for (x in 0 until side) assertEquals("$x $y", if (x in 30..33 && y in 29..32) 33.0 else 36.0, out.dbz(x, y) ?: 0.0, 0.0)
        val clear = lay(near { x, y -> if (x in 30..33 && y in 29..32) null else 36.0 }, wide { x, _ -> if (x < 5) 36.0 else null })
        assertEquals("but not where there is no storm", null, clear.dbz(31, 31))
    }

    /** Between two showers the sky really is clear. */
    @Test fun aGapThatIsOpenStaysOpen() {
        val out = lay(near { x, _ -> if (x in 30..33) null else 36.0 }, wide { _, _ -> 30.0 })
        assertEquals(null, out.dbz(31, 32))
        assertEquals(36.0, out.dbz(20, 32)!!, 0.0)
    }

    /** Storms above Fort Novosel on December 23, 2026, with a gap 28 kilometers long right through the station. */
    @Test fun aRealStorm() {
        fun read(name: String) = Pixels.decode(Fixtures.bytes("radar/$name.png"))!!.let { Keys.noaa.read(it.argb) }
        val station = read("close_station")
        val mosaic = read("close_mosaic")
        val out = Inlay.lay(station, mosaic, 256, 256, 2)
        fun ByteArray.rain() = count { it.toInt() and 0xFF >= Scales.dbz(7.0) } / size.toDouble()
        fun ByteArray.detail(width: Int) = indices.filter { it % width != 0 && this[it].toInt() != 0 && this[it - 1].toInt() != 0 }.let { all -> all.sumOf { abs((this[it].toInt() and 0xFF) - (this[it - 1].toInt() and 0xFF)) } / 2.0 / all.size }
        assertEquals("it rains everywhere", 1.0, mosaic.rain(), 0.001)
        assertTrue("the station misses some: ${station.rain()}", station.rain() < 0.993)
        assertTrue("nothing is missing: ${out.rain()}", out.rain() > 0.998)
        assertTrue("and it is as sharp as the station: ${out.detail(256)} of ${station.detail(256)} dBZ from pixel to pixel", out.detail(256) > 0.93 * station.detail(256))
    }
}
