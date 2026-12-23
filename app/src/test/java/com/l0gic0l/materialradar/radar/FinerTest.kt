package com.l0gic0l.materialradar.radar

import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinerTest {
    private fun fine(grid: FloatArray, width: Int, height: Int, times: Int): FloatArray {
        val finer = Finer(width, height, times)
        val row = FloatArray(width * times)
        return FloatArray(grid.size * times * times).also { out -> for (y in 0 until height * times) { finer.row(grid, y, 0, row); row.copyInto(out, y * row.size) } }
    }

    @Test fun aSlopeStaysASlope() {
        val grid = FloatArray(9 * 7) { 3f * (it % 9) - 2f * (it / 9) }
        for (times in listOf(1, 2, 4, 8)) {
            val out = fine(grid, 9, 7, times)
            for (y in 2 * times until 5 * times) for (x in 2 * times until 7 * times) {
                assertEquals("$times $x $y", 3f * ((x + 0.5f) / times - 0.5f) - 2f * ((y + 0.5f) / times - 0.5f), out[y * 9 * times + x], 1e-4f)
            }
        }
    }

    /** Nothing may look stronger than it was measured. */
    @Test fun neverGoesBeyondWhatItWasGiven() {
        val random = Random(7)
        val grid = FloatArray(12 * 12) { random.nextFloat() * 60 }
        val out = fine(grid, 12, 12, 4)
        assertTrue(out.min() >= grid.min() && out.max() <= grid.max())
        assertTrue("and yet follows it", out.max() > 40 && out.min() < 20)
    }

    @Test fun anEvenFieldIsEvenUpToItsEdges() {
        assertArrayEquals(FloatArray(5 * 4 * 16) { 21f }, fine(FloatArray(5 * 4) { 21f }, 5, 4, 4), 1e-4f)
    }

    @Test fun aPartOfARow() {
        val grid = FloatArray(10 * 10) { (it * 37 % 50).toFloat() }
        val finer = Finer(10, 10, 4)
        val whole = FloatArray(40).also { finer.row(grid, 17, 0, it) }
        val part = FloatArray(11).also { finer.row(grid, 17, 9, it) }
        assertArrayEquals(whole.copyOfRange(9, 20), part, 0f)
    }
}
