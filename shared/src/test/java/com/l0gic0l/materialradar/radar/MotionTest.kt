package com.l0gic0l.materialradar.radar

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finding out how what is on one picture has moved until the next. */
class MotionTest {
    private val window = MapWindow(8, 4096, 6144, 384, 320)

    /** A shower: where it is, how wide, how strong. */
    private class Shower(val x: Double, val y: Double, val wide: Double, val dbz: Double)
    private val sky = Random(7).let { r -> List(26) { Shower(r.nextDouble(-60.0, 440.0), r.nextDouble(-60.0, 380.0), r.nextDouble(7.0, 24.0), r.nextDouble(28.0, 58.0)) } }

    private fun draw(showers: List<Shower>, window: MapWindow = this.window, scale: Scale = Scale.TYPED): Frame {
        val times = 1 shl 8 - window.zoom
        return Frame(ByteArray(window.width * window.height) { i ->
            val x = (i % window.width + 0.5) * times + window.x * times - 4096
            val y = (i / window.width + 0.5) * times + window.y * times - 6144
            val dbz = showers.maxOf { s -> (s.dbz + 10) * exp(-(hypot(x - s.x, y - s.y) / s.wide).let { it * it } / 2) - 10 }
            if (dbz < 5) 0 else if (scale == Scale.TYPED) Scales.typed(Kind.RAIN, dbz) else Scales.dbz(dbz)
        }, window, scale)
    }
    private fun List<Shower>.moved(by: (Shower) -> Pair<Double, Double>) = map { s -> by(s).let { (x, y) -> Shower(s.x + x, s.y + y, s.wide, s.dbz) } }

    /** How far off the motion is at the showers in the middle of the picture. */
    private fun off(m: Motion, right: (Shower) -> Double, below: (Shower) -> Double) =
        sky.filter { it.x in 40.0..340.0 && it.y in 40.0..280.0 }.map { s -> hypot(m.right(s.x + right(s) / 2, s.y + below(s) / 2) - right(s), m.below(s.x + right(s) / 2, s.y + below(s) / 2) - below(s)) }

    @Test fun findsWhereAndHowFar() {
        val far = off(Motion.between(draw(sky), draw(sky.moved { 11.0 to -6.0 }))!!, { 11.0 }, { -6.0 })
        assertTrue("on average off by ${far.average()} pixels", far.average() < 0.8)
        assertTrue("at worst by ${far.max()}", far.max() < 2.5)
        val near = off(Motion.between(draw(sky), draw(sky.moved { -0.7 to 0.4 }))!!, { -0.7 }, { 0.4 })
        assertTrue("also less than a pixel: off by ${near.average()}", near.average() < 0.25)
    }

    @Test fun whatStandsStillStands() {
        val m = Motion.between(draw(sky), draw(sky))!!
        assertEquals(0.0, off(m, { 0.0 }, { 0.0 }).max(), 0.01)
    }

    /** In a hurricane it goes to every side at once. */
    @Test fun differentPlacesMoveDifferently() {
        val turn = 0.08
        fun to(s: Shower) = (s.x - 192) to (s.y - 160)
        fun around(s: Shower) = to(s).let { (x, y) -> (x * cos(turn) - y * sin(turn) - x) to (x * sin(turn) + y * cos(turn) - y) }
        val off = off(Motion.between(draw(sky), draw(sky.moved(::around)))!!, { around(it).first }, { around(it).second })
        assertTrue("off by ${off.average()} pixels", off.average() < 1.0)
    }

    /** The storms of the last pictures say where to look for them on the next, even when they have moved by more than their size. */
    @Test fun whatIsKnownHelps() {
        val fast = 34.0
        val lone = sky.filterIndexed { i, _ -> i % 4 == 0 }.map { Shower(it.x, it.y, 6.0, 50.0) }
        val now = Motion.between(draw(lone), draw(lone.moved { fast to 0.0 }), Motion.between(draw(lone.moved { -fast / 2 to 0.0 }), draw(lone)), times = 2f)!!
        val off = lone.filter { it.x in 60.0..300.0 && it.y in 40.0..280.0 }.map { abs(now.right(it.x + fast / 2, it.y) - fast) }
        assertTrue("off by $off", off.average() < 1.5)
        // Where there is nothing to be seen, it goes on as before.
        val clear = Motion.between(draw(emptyList<Shower>() + Shower(-900.0, -900.0, 5.0, 40.0)), draw(listOf(Shower(-900.0, -900.0, 5.0, 40.0))), now)!!
        assertEquals(now.right(200.0, 160.0), clear.right(200.0, 160.0), 0.5)
    }

    /** The forecast is coarser than what is measured, and after the map was moved the pictures begin elsewhere. */
    @Test fun picturesOfDifferentSections() {
        val beside = MapWindow(8, 4096 + 64, 6144 - 32, 384, 320)
        val shifted = Motion.between(draw(sky), draw(sky.moved { 9.0 to 5.0 }, beside, Scale.DBZ))!!
        assertEquals("what both show", MapWindow(8, 4160, 6144, 320, 288), shifted.window)
        val coarse = MapWindow(7, 2048, 3072, 192, 160)
        val mixed = Motion.between(draw(sky), draw(sky.moved { 9.0 to 5.0 }, coarse))!!
        assertEquals("in pixels of the coarser one", coarse, mixed.window)
        for (s in sky.filter { it.x in 110.0..300.0 && it.y in 60.0..240.0 }) {
            assertEquals(9.0, shifted.right(s.x + 4.5 - 64, s.y + 2.5), 2.0)
            assertEquals(4.5, mixed.right(s.x / 2 + 2.25, s.y / 2 + 1.25), 1.2)
        }
        assertNull("nothing in common", Motion.between(draw(sky), draw(sky, MapWindow(8, 9000, 6144, 64, 64))))
        assertNotNull(Motion.between(draw(sky, MapWindow(8, 4096, 6144, 64, 64)), draw(sky, MapWindow(8, 4096, 6144, 64, 64))))
    }

    /** Around the date line the same place has two numbers. */
    @Test fun acrossTheDateLine() {
        val world = 256 shl 8
        fun at(x: Int, showers: List<Shower>) = draw(showers).let { Frame(it.data, MapWindow(8, x, 6144, 384, 320), it.scale) }
        val m = Motion.between(at(world - 100, sky), at(-100, sky.moved { 8.0 to 0.0 }))!!
        assertEquals(384, m.window.width)
        assertEquals(8.0, m.right(192.0, 160.0), 1.5)
    }

    /** Wherever it is asked for, in pixels of whatever is painted there. */
    @Test fun forAnotherSection() {
        val m = Motion.between(draw(sky), draw(sky.moved { 12.0 to -4.0 }))!!
        val finer = m.on(MapWindow(10, 4 * 4096 + 256, 4 * 6144 + 128, 512, 512))
        assertEquals(MapWindow(10, 4 * 4096 + 256, 4 * 6144 + 128, 512, 512), finer.window)
        assertEquals(4 * m.right(64 + 50.0, 32 + 60.0), finer.right(200.0, 240.0), 1.0)
        assertEquals(4 * m.below(64 + 50.0, 32 + 60.0), finer.below(200.0, 240.0), 1.0)
    }
}
