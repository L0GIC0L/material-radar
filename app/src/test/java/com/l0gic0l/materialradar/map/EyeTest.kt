package com.l0gic0l.materialradar.map

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.radar.WindField
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EyeTest {
    private val out = FloatArray(2)
    private fun Eye.see(at: LatLon): Pair<Float, Float> { toScreen(at, 400f, 800f, out); return out[0] to out[1] }

    @Test fun placesOnTheScreen() {
        val eye = Eye(LatLon(40.0, -80.0), 7.0, 0.0)
        assertEquals(200f to 400f, eye.see(LatLon(40.0, -80.0)))
        val (x, y) = eye.see(LatLon(40.0, -79.0))
        assertEquals(512 * 128 / 360f, x - 200, 0.1f)
        assertEquals(400f, y, 0.01f)
        assertTrue("north is up", eye.see(LatLon(41.0, -80.0)).second < 400)
        // The other way around, also across the date line.
        for (e in listOf(eye, eye.copy(bearing = 35.0), Eye(LatLon(10.0, 179.5), 5.0, 0.0))) for (p in listOf(120f to 700f, 390f to 10f)) {
            val at = e.fromScreen(p.first, p.second, 400f, 800f)
            assertTrue(at.lon in -180.0..180.0)
            val (bx, by) = e.see(at)
            assertEquals(p.first, bx, 0.1f)
            assertEquals(p.second, by, 0.1f)
        }
    }

    @Test fun turnedToTheEast() {
        val (x, y) = Eye(LatLon(40.0, -80.0), 7.0, 90.0).see(LatLon(40.0, -79.0))
        assertEquals(200f, x, 0.1f)
        assertTrue("east is up", y < 230)
    }

    @Test fun aDotIsSoManyMeters() {
        assertEquals(156543.03 / 2 / 128 * 0.766, Eye(LatLon(40.0, -80.0), 7.0, 0.0).metersPerDp, 1.0)
        // Turned, more of the world has to be loaded for the same screen.
        val v = Eye(LatLon(40.0, -80.0), 7.0, 45.0).viewport(400f, 800f)
        assertEquals(1200 * 0.7071f, v.width, 1f)
        assertEquals(v.width, v.height, 0.1f)
    }

    /** The particles drift with the wind: east when it blows from the west. */
    @Test fun windDrifts() {
        val field = WindField(20.0, -120.0, 1.0, 40, 60, FloatArray(2400) { 10f }, FloatArray(2400))
        val eye = Eye(LatLon(40.0, -90.0), 6.0, 0.0)
        val drift = Drift(300, seed = 1)
        repeat(60) { drift.step(field, eye, 400f, 800f, 1 / 60f) }
        var moved = 0
        drift.trails(eye, 400f, 800f) { _, lines, count ->
            for (i in 0 until count step 4) {
                assertTrue("only sideways", abs(lines[i + 1] - lines[i + 3]) < 0.01f)
                assertTrue("to the right", lines[i + 2] >= lines[i])
                if (hypot(lines[i + 2] - lines[i], lines[i + 3] - lines[i + 1]) > 0.3f) moved++
            }
        }
        assertTrue("$moved", moved > 500)
    }

    @Test fun noWindNoParticles() {
        val drift = Drift(50, seed = 1)
        val field = WindField(20.0, -120.0, 1.0, 5, 5, FloatArray(25) { 10f }, FloatArray(25))
        repeat(30) { drift.step(field, Eye(LatLon(-40.0, 90.0), 6.0, 0.0), 400f, 800f, 1 / 60f) }
        var drawn = 0
        drift.trails(Eye(LatLon(-40.0, 90.0), 6.0, 0.0), 400f, 800f) { _, _, count -> drawn += count }
        assertEquals(0, drawn)
        assertArrayEquals(FloatArray(2), FloatArray(2), 0f)
    }
}
