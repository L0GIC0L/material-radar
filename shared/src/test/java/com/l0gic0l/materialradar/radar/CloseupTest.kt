package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The scans of a station nearby, laid into the mosaic. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class CloseupTest {
    private val baltimore = LatLon(39.29, -76.61)
    private fun choice(at: LatLon, zoom: Double = 7.0, product: Product = Product.TYPE, sharp: Boolean = true, now: Site? = null) = RadarSource.measured(at, zoom, product, sharp, now).map { it.name }

    @Test fun closeUpTheStationsAroundComeFirst() {
        assertEquals(listOf("KLWX", "KDOX", "NOAA", "RainViewer"), choice(baltimore))
        assertEquals(listOf("KPBZ", "NOAA", "RainViewer"), choice(LatLon(40.44, -80.0), product = Product.REFLECTIVITY))
        assertEquals("far from every station", listOf("NOAA", "RainViewer"), choice(LatLon(43.9, -120.0)))
        assertEquals("from far away the mosaic is fine enough", listOf("NOAA", "RainViewer"), choice(baltimore, zoom = 6.4))
        assertEquals("a station has no other heights", listOf("NOAA", "RainViewer"), choice(baltimore, product = Product.COMPOSITE))
        assertEquals("switched off", listOf("NOAA", "RainViewer"), choice(baltimore, sharp = false))
        assertEquals(listOf("RainViewer"), choice(LatLon(52.5, 13.4)))
    }

    /** Between two stations a finger's breadth must not load everything anew each time. */
    @Test fun aStationStaysUntilAnotherIsClearlyNearer() {
        val between = LatLon(38.95, -76.4)
        assertEquals("KDOX", choice(between).first())
        assertEquals("KLWX", choice(between, now = Sites.of("KLWX")).first())
        assertEquals("KDOX", choice(LatLon(38.85, -75.8), now = Sites.of("KLWX")).first())
    }

    private fun minutes(vararg m: Double, name: String) = m.map { Moment((it * 60).toLong(), "$name$it") }

    /** Between two scans a storm moves for miles. A minute or two after a scan the mosaic has taken it in, and only then do both show the storm in the same place. */
    @Test fun eachScanHasTheMosaicThatContainsIt() {
        val wide = minutes(*(0..30).map { it * 2.0 }.toDoubleArray(), name = "m")
        val loop = Closeup.line(minutes(3.2, 8.9, 15.0, 20.4, 26.0, 31.0, 37.0, 42.5, 48.0, 53.0, 58.0, name = "s"), wide)
        assertEquals(listOf("s3.2|m4.0", "s8.9|m10.0", "s15.0|m16.0", "s20.4|m22.0"), loop.take(4).map { it.key })
        assertEquals(11, loop.size)
        assertEquals("at the time of the scan", 192L, loop.first().time)
    }

    /** What is new is shown right away, and gets the mosaic that fits it best as soon as that is there. */
    @Test fun theNewestScanTakesTheNewestMosaicAtFirst() {
        val scans = minutes(40.0, 45.0, 47.4, name = "s")
        fun newest(mosaic: Int) = Closeup.line(scans, minutes(*(0..mosaic step 2).map { it.toDouble() }.toDoubleArray(), name = "m")).last().key
        assertEquals("s47.4|m46.0", newest(46))
        assertEquals("s47.4|m48.0", newest(48))
        assertEquals("44 is too long ago", "s45.0|m44.0", newest(44))
    }

    /** What is shown last has to be what is going on now, even if it is coarser. */
    @Test fun theMosaicTakesOverWhereAScanIsOverdue() {
        val wide = minutes(*(0..30).map { it * 2.0 }.toDoubleArray(), name = "m")
        val loop = Closeup.line(minutes(0.0, 5.0, 10.0, 15.0, 32.0, 37.0, 42.0, 47.0, name = "s"), wide)
        assertEquals(listOf("|m56.0", "|m58.0", "|m60.0"), loop.takeLast(3).map { it.key })
        assertEquals("and in a gap", listOf("s15.0|m16.0", "|m24.0", "s32.0|m34.0"), loop.filter { it.time in 15 * 60..32 * 60 }.map { it.key })
        assertEquals(loop.sortedBy { it.time }, loop)
    }

    @Test fun aStationThatFellSilentIsNotAsked() {
        val wide = minutes(*(0..30).map { it * 2.0 }.toDoubleArray(), name = "m")
        assertEquals(emptyList<Moment>(), Closeup.line(minutes(0.0, 5.0, 10.0, 15.0, 20.0, name = "s"), wide))
        assertEquals(emptyList<Moment>(), Closeup.line(emptyList(), wide))
        assertEquals(emptyList<Moment>(), Closeup.line(minutes(5.0, name = "s"), emptyList()))
    }

    private val asked = mutableListOf<String>()
    private fun web(vararg down: String) = object : Web {
        override suspend fun bytes(url: String, maxAge: Int): ByteArray {
            synchronized(asked) { asked += url }
            if (down.any { it in url }) throw WebError(503)
            return Fixtures.bytes(when { "keox_sr_bref" in url -> "radar/close_station.png"; "pcpn_typ" in url -> "radar/close_type.png"; else -> "radar/close_mosaic.png" })
        }
    }
    private val storm = Closeup(Mosaic(Mosaic.Region.CONUS, Product.TYPE), Sites.of("KEOX")!!)
    private val above = MapWindow(9, 34240, 53312, 256, 256)
    private val moment = Moment(Instant.parse("2026-12-23T11:46:06Z").epochSecond, "2026-12-23T11:46:06.000Z|2026-12-23T11:46:00.000Z")

    @Test fun aFrameFromThreePictures() = runTest {
        val frame = storm.load(web(), moment, above)!!
        assertEquals(Scale.TYPED, frame.scale)
        assertEquals(above, frame.window)
        assertEquals("the same place in each", 3, asked.count { "bbox=${above.bbox()}" in it })
        fun url(layer: String) = asked.single { "layers=$layer&" in it }
        assertTrue(url("keox_sr_bref"), "width=256&height=256" in url("keox_sr_bref") && url("keox_sr_bref").endsWith("time=2026-12-23T11:46:06.000Z"))
        assertTrue("a pixel of the mosaic is as good as four", "width=128&height=128" in url("conus_bref_qcd") && url("conus_bref_qcd").endsWith("time=2026-12-23T11:46:00.000Z"))
        assertTrue("width=64&height=64" in url("conus_pcpn_typ"))
        assertTrue("it rains everywhere", frame.data.count { it.toInt() != 0 } > 0.998 * 256 * 256)
        assertEquals("NOAA KEOX", storm.credit)
    }

    /** Without the station there is still a radar, and it says the same where it is coarser. */
    @Test fun aScanThatCannotBeHad() = runTest {
        val sharp = storm.load(web(), moment, above)!!
        val coarse = storm.load(web("keox"), moment, above)!!
        assertEquals("tried twice", 3, asked.count { "keox_sr_bref" in it })
        fun mean(f: Frame) = f.data.map { Scales.typedDbzAt(it.toInt() and 0xFF) }.average()
        assertEquals(mean(sharp), mean(coarse), 1.5)
        assertFalse(sharp.data.contentEquals(coarse.data))
    }

    @Test fun aMomentOfTheMosaicAlone() = runTest {
        val frame = storm.load(web(), moment.copy(key = "|2026-12-23T11:46:00.000Z"), above)!!
        assertTrue(asked.none { "keox" in it })
        assertTrue(frame.data.count { it.toInt() != 0 } > 65_000)
    }

    @Test fun strengthAlone() = runTest {
        val plain = Closeup(Mosaic(Mosaic.Region.CONUS, Product.REFLECTIVITY), Sites.of("KEOX")!!)
        assertEquals(Scale.DBZ, plain.load(web(), moment, above)!!.scale)
        assertTrue(asked.none { "pcpn_typ" in it })
    }
}
