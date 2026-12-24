package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class SourcesTest {
    private val asked = mutableListOf<String>()
    private val web = object : Web {
        override suspend fun bytes(url: String, maxAge: Int): ByteArray {
            synchronized(asked) { asked += url }
            return Fixtures.bytes(
                when {
                    "GetCapabilities" in url -> "radar/capabilities.xml"
                    "weather-maps.json" in url -> "radar/rainviewer.json"
                    "tilecache.rainviewer" in url -> "radar/rainviewer.png"
                    "layers=conus_bref_qcd" in url || "layers=conus_cref_qcd" in url -> "radar/noaa_dbz.png"
                    "layers=conus_pcpn_typ" in url -> "radar/noaa_type.png"
                    "layers=conus_neet_v18" in url -> "radar/noaa_tops.png"
                    "_bvel" in url -> "radar/velocity.png"
                    // A new run comes in hour by hour. This one has got as far as the sixth.
                    "refd_0000.json" in url || "refd_0360.json" in url -> return """{"model_init_utc": "2026-12-22T23:00:00Z", "forecast_minute": 0.0}""".encodeToByteArray()
                    "refd_1080.json" in url -> return """{"model_init_utc": "2026-12-22T22:00:00Z", "forecast_minute": 1080.0}""".encodeToByteArray()
                    "hrrr::REFP" in url -> "radar/hrrr_type.png"
                    "hrrr::REFD" in url -> "radar/iem_dbz.png"
                    else -> throw WebError(404)
                },
            )
        }
    }
    private val tile = MapWindow(7, 30 * 256, 51 * 256, 256, 256)

    @Test fun theRightServiceForThePlace() {
        fun at(lat: Double, lon: Double, zoom: Double = 7.0) = RadarSource.measured(LatLon(lat, lon), zoom, Product.TYPE, sharp = false).first().name
        assertEquals("NOAA", at(40.44, -80.0))
        assertEquals("NOAA", at(61.2, -149.9))
        assertEquals("NOAA", at(21.3, -157.8))
        assertEquals("NOAA", at(18.4, -66.0))
        assertEquals("NOAA", at(13.45, 144.8))
        assertEquals("RainViewer", at(52.5, 13.4))
        assertEquals("RainViewer", at(-33.9, 151.2))
        assertEquals("the whole world is in view", "RainViewer", at(40.44, -80.0, zoom = 1.5))
    }

    @Test fun timesFromTheMapServer() = runTest {
        val source = Mosaic(Mosaic.Region.CONUS, Product.TYPE)
        val moments = source.moments(web)
        assertEquals(60, moments.size)
        assertEquals(Instant.parse("2026-12-22T22:32:07Z").epochSecond, moments.first().time)
        assertTrue(moments.zipWithNext().all { (a, b) -> a.time < b.time })
        assertTrue(asked.single(), "/geoserver/conus/conus_bref_qcd/ows?" in asked.single())
    }

    @Test fun aFrameOfRainAndSnow() = runTest {
        val source = Mosaic(Mosaic.Region.CONUS, Product.TYPE)
        val frame = source.load(web, Moment(1797985200, "2026-12-23T00:20:00.000Z"), tile)!!
        assertEquals(Scale.TYPED, frame.scale)
        assertEquals(256 * 256, frame.data.size)
        assertEquals(2, asked.size)
        assertTrue(asked.all { "bbox=${tile.bbox()}" in it && "time=2026-12-23T00:20:00.000Z" in it && "srs=EPSG:3857" in it })
        assertTrue(frame.data.count { it.toInt() != 0 } > 5000)
    }

    /** Without the picture that tells rain from snow there is still a radar. */
    @Test fun rainWhenTheTypeIsMissing() = runTest {
        val partly = object : Web { override suspend fun bytes(url: String, maxAge: Int) = if ("pcpn_typ" in url) throw WebError(500) else web.bytes(url, maxAge) }
        val frame = Mosaic(Mosaic.Region.CONUS, Product.TYPE).load(partly, Moment(1797985200, "x"), tile)!!
        assertTrue(frame.data.count { it.toInt() != 0 } > 5000)
    }

    @Test fun tilesAreJoined() = runTest {
        val wide = MapWindow(6, 14 * 256, 25 * 256, 512, 256)
        val frame = Hrrr(typed = true).load(web, Moment(1797980400, "F0060-202612222200"), wide)!!
        assertEquals(2, asked.size)
        assertTrue(asked.any { it.endsWith("hrrr::REFP-F0060-202612222200/6/14/25.png") } && asked.any { it.endsWith("hrrr::REFP-F0060-202612222200/6/15/25.png") })
        // The same tile twice, side by side.
        assertTrue((0 until 256).all { frame.data[100 * 512 + it] == frame.data[100 * 512 + 256 + it] })
    }

    /** Of the newest run that is there from the first hour to the last. */
    @Test fun forecastTimes() = runTest {
        val moments = Hrrr(typed = true).moments(web)
        assertEquals(73, moments.size)
        assertEquals(Instant.parse("2026-12-22T22:00:00Z").epochSecond, moments[0].time)
        assertEquals("F0015-202612222200", moments[1].key)
        assertEquals("F1080-202612222200", moments.last().key)
    }

    @Test fun worldwide() = runTest {
        val source = RainViewer()
        val moments = source.moments(web)
        assertEquals(13, moments.size)
        source.load(web, moments.last(), MapWindow(7, 30 * 256, 50 * 256, 512, 512))
        assertTrue(asked.last(), asked.last().startsWith("https://tilecache.rainviewer.com/v2/radar/") && "/512/6/15/25/2/0_1.png" in asked.last())
    }

    @Test fun oneStation() = runTest {
        val source = Station("KFWS", velocity = true)
        source.load(web, Moment(0, "2026-12-23T00:20:00.000Z"), tile)!!
        assertTrue(asked.single(), "/geoserver/kfws/kfws_sr_bvel/ows?" in asked.single() && "layers=kfws_sr_bvel" in asked.single())
        assertEquals(Scale.KNOTS, source.scale)
    }

    @Test fun theLoop() {
        val t0 = 1797985200L
        val past = (0 until 60).map { Moment(t0 - (59 - it) * 120L + it % 3, "p$it") }
        val ahead = (0..72).map { Moment(t0 - 2 * 3600 + it * 900L, "a$it") }
        val prefs = RadarPrefs(length = LoopLength.HOUR, step = LoopStep.NORMAL, ahead = LookAhead.SHORT)
        val slots = Loop.build(past, ahead, prefs)
        val measured = slots.filter { !it.ahead }
        assertEquals(13, measured.size)
        assertEquals(past.last().time, measured.last().time)
        assertTrue(measured.zipWithNext().all { (a, b) -> b.time - a.time in 170..430 })
        val later = slots.filter { it.ahead }
        assertTrue(later.first().time > past.last().time + 300)
        assertTrue(later.last().time <= past.last().time + 3 * 3600 + 900 && later.size in 11..13)
        assertEquals(slots.map { it.time }.sorted(), slots.map { it.time })

        assertEquals(31, Loop.build(past, emptyList(), prefs.copy(step = LoopStep.FINE)).size)
        assertEquals(13, Loop.build(past, ahead, prefs.copy(length = LoopLength.TWO, step = LoopStep.COARSE, ahead = LookAhead.OFF)).size)
        assertEquals(emptyList<Slot>(), Loop.build(emptyList(), ahead, prefs))
        // Eighteen hours in quarters would be 72 pictures.
        assertTrue(Loop.build(past, ahead, prefs.copy(ahead = LookAhead.LONG)).count { it.ahead } in 20..40)
    }
}
