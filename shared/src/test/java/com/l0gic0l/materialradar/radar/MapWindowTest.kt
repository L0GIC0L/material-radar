package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapWindowTest {
    private val pittsburgh = LatLon(40.44, -80.0)
    private fun phone(center: LatLon = pittsburgh, zoom: Double = 7.0) = Viewport(center, zoom, 411f, 800f)

    @Test fun aTileHasTheBoundsTheServicesExpect() {
        val w = MapWindow(7, 30 * 256, 51 * 256, 256, 256)
        assertEquals("-10644926.31,3757032.81,-10331840.24,4070118.88", w.bbox())
        assertEquals(listOf(Tile(7, 30, 51, 0, 0)), w.tiles(256))
        assertEquals(-95.625, w.west, 1e-9)
        assertEquals(-92.8125, w.east, 1e-9)
    }

    @Test fun covers() {
        val w = MapWindow.around(phone(), 3..8, grid = 64)
        assertEquals(8, w.zoom)
        assertTrue(w.width in 600..760 && w.height in 1180..1330)
        assertEquals(0, w.x % 64)
        assertEquals(0, w.height % 64)
        assertTrue(w.covers(phone()))
        // A little further it is still on the picture, much further it is not.
        assertTrue(w.covers(phone(LatLon(40.6, -80.3))))
        assertFalse(w.covers(phone(LatLon(42.5, -80.0))))
        assertFalse(w.covers(phone(zoom = 5.0)))
    }

    @Test fun staysWithinWhatTheServiceHas() {
        assertEquals(8, MapWindow.around(phone(zoom = 12.0), 3..8, 64).zoom)
        assertEquals(3, MapWindow.around(phone(zoom = 0.5), 3..8, 64).zoom)
        // Close up, a few pixels are all there is to see; the picture still has a sensible size.
        val near = MapWindow.around(phone(zoom = 12.0), 3..8, 64)
        assertTrue(near.width >= 64 && near.width <= 192)
    }

    @Test fun aTabletDoesNotGetAPictureTooBigToAnimate() {
        val w = MapWindow.around(Viewport(pittsburgh, 7.0, 1920f, 1200f), 3..8, 64)
        assertTrue("${w.width} x ${w.height}", w.width.toLong() * w.height <= MapWindow.MOST_PIXELS * 1.2)
        assertTrue(w.covers(Viewport(pittsburgh, 7.0, 1920f, 1200f)))
    }

    @Test fun findsPixels() {
        val w = MapWindow(7, 30 * 256, 51 * 256, 256, 256)
        assertEquals(0, w.index(LatLon(w.north - 1e-6, w.west + 1e-6)))
        assertEquals(256 * 256 - 1, w.index(LatLon(w.south + 1e-6, w.east - 1e-6)))
        assertEquals(-1, w.index(LatLon(w.north + 0.1, w.west)))
        assertEquals(-1, w.index(pittsburgh))
    }

    @Test fun acrossTheDateLine() {
        val w = MapWindow.around(phone(LatLon(-17.0, 179.5), 6.0), 3..7, 256)
        val tiles = w.tiles(256)
        assertTrue(tiles.any { it.x == 0 } && tiles.any { it.x == 127 })
        assertTrue(tiles.all { it.x in 0..127 && it.y in 0..127 })
        // Fiji lies on both sides of it.
        assertTrue(w.index(LatLon(-17.0, 179.9)) >= 0 && w.index(LatLon(-17.0, -179.9)) >= 0)
    }

    @Test fun nothingAboveThePoles() {
        val w = MapWindow.around(phone(LatLon(84.9, 0.0), 2.0), 3..7, 256)
        assertTrue(w.y >= 0)
        assertTrue(w.tiles(256).all { it.y >= 0 })
    }
}
