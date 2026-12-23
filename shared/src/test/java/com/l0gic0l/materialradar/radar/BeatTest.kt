package com.l0gic0l.materialradar.radar

import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The beat of the loop, in step with the display. */
@OptIn(ExperimentalCoroutinesApi::class)
class BeatTest {
    /** How many frames of a display each of so many pictures is seen for, if it takes [work] milliseconds to paint one, and how far the loop has gone in them for each millisecond. */
    private fun seen(hertz: Double, pictures: Int, first: Double, work: (Int) -> Long = { 8 }): Pair<List<Int>, Double> {
        val seen = mutableListOf<Int>()
        var gone = 0.0
        var from = 0L
        var to = 0L
        runTest {
            val beat = Beat(FakeDisplay({ testScheduler.currentTime }, hertz, first))
            beat.rest(0)
            repeat(pictures) {
                val step = beat.next()
                if (it > 0) gone += step
                delay(work(it))
                beat.wait()
                to = testScheduler.currentTime
                if (it == 0) from = to
                // It is seen with the frame that begins now or next.
                seen += floor((to - first) * hertz / 1000 + 1e-6).roundToInt()
            }
        }
        return seen.zipWithNext { a, b -> b - a } to gone / (to - from)
    }

    @Test fun everyPictureGetsAsManyFramesAsTheOthers() {
        for ((hertz, frames) in listOf(60.0 to 2, 90.0 to 3, 120.0 to 4, 144.0 to 5, 50.0 to 2)) for (first in listOf(0.0, 3.7, 12.9)) {
            val (seen, speed) = seen(hertz, 200, first)
            assertEquals("$hertz Hz from $first on", setOf(frames), seen.toSet())
            assertEquals("the loop is as fast as ever at $hertz Hz", 1.0, speed, 0.01)
        }
    }

    /** No display is exactly as fast as it says. */
    @Test fun alsoOnADisplayThatIsALittleOff() {
        for (hertz in listOf(59.94, 60.05, 119.7, 90.2)) {
            val (seen, speed) = seen(hertz, 1500, 5.0)
            assertEquals("$hertz Hz: ${seen.groupingBy { it }.eachCount()}", 1, seen.toSet().size)
            assertEquals(1.0, speed, 0.01)
        }
    }

    /** Who needs longer shows fewer pictures, as evenly as can be, and the loop does not get slower. */
    @Test fun slowOnesKeepStepAsWell() {
        val (seen, speed) = seen(60.0, 200, 2.0) { 45 }
        assertEquals(setOf(3), seen.toSet())
        assertEquals(1.0, speed, 0.01)
        val (now, then) = seen(60.0, 200, 2.0) { if (it % 20 == 10) 60 else 8 }
        assertTrue("$now", now.count { it != 2 } <= 10 && now.all { it in 2..4 })
        assertEquals(1.0, then, 0.01)
    }

    /** Nobody wants to be taken to another time after something has held up the whole device. */
    @Test fun afterALongBreakItGoesOnWhereItWas() = runTest {
        val beat = Beat(FakeDisplay({ testScheduler.currentTime }))
        beat.rest(0)
        beat.next()
        beat.wait()
        delay(5000)
        assertEquals(1000 / 30.0, beat.next(), 0.01)
    }
}
