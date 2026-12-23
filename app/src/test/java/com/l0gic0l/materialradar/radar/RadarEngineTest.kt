package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every service at once: pictures of a single color in the size asked for, at times that move on with the clock. */
class FakeRadar(private val now: () -> Long) : Web {
    val pictures = mutableListOf<String>()
    val down = mutableSetOf<String>()

    /** Seconds by which NOAA is behind. */
    var late = 0L

    /** 30 dBZ of rain on NOAA's scale. */
    var noaa = 0xFF0B880F.toInt()

    private fun times(step: Long, count: Int, late: Long = 0) = ((now() - late) / step * step).let { last -> (count - 1 downTo 0).joinToString(",") { Instant.ofEpochSecond(last - it * step).toString().replace("Z", ".000Z") } }
    private fun layers(vararg names: String, times: String) = names.joinToString("") { "<Layer><Name>$it</Name><Extent name=\"time\" default=\"x\">$times</Extent></Layer>" }

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        delay(200)
        down.firstOrNull { it in url }?.let { throw if (it == "offline") IOException() else WebError(503) }
        if ("offline" in down) throw IOException()
        fun size(name: String) = Regex("[?&]$name=(\\d+)").find(url)!!.groupValues[1].toInt()
        val text = when {
            "GetCapabilities" in url && "opengeo" in url -> layers("conus_bref_qcd", "conus_cref_qcd", "conus_neet_v18", "kpbz_sr_bvel", "kpbz_sr_bref", times = times(120, 60, late))
            "GetCapabilities" in url && "satellite" in url -> layers("goes_longwave_imagery", times = times(300, 78))
            "GetCapabilities" in url && "lightning" in url -> layers("ldn_lightning_strike_density", times = times(900, 16, late = 900))
            "weather-maps.json" in url -> """{"host":"https://tilecache.rainviewer.com","radar":{"past":[${(12 downTo 0).joinToString(",") { ((now() / 600 - it) * 600).let { t -> "{\"time\":$t,\"path\":\"/v2/radar/$t\"}" } }}]}}"""
            "refd_0000.json" in url -> """{"model_init_utc": "${Instant.ofEpochSecond(now() / 3600 * 3600 - 3600)}"}"""
            else -> null
        }
        if (text != null) return text.encodeToByteArray()
        synchronized(pictures) { pictures += url }
        return when {
            "pcpn_typ" in url -> png(size("width"), size("height"), 0xFF0450A4.toInt())
            "rainviewer" in url -> png(512, 512, 0xFF0088BB.toInt())
            "tile.py" in url -> png(256, 256, 0xFF04E9E7.toInt())
            "satellite" in url -> png(size("width"), size("height"), 0xFFB4B4B4.toInt())
            "lightning" in url -> png(size("width"), size("height"), 0xFFFF0000.toInt())
            else -> png(size("width"), size("height"), noaa)
        }
    }

    fun count(part: String) = synchronized(pictures) { pictures.count { part in it } }

    companion object {
        private val made = mutableMapOf<Triple<Int, Int, Int>, ByteArray>()
        fun png(width: Int, height: Int, color: Int): ByteArray = synchronized(made) {
            made.getOrPut(Triple(width, height, color)) {
                val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class RadarEngineTest {
    private val pittsburgh = LatLon(40.44, -80.0)
    private val start = 1797985200L
    private lateinit var web: FakeRadar

    private class Shown : Screen {
        val layers = mutableMapOf<Layer, MapWindow?>()
        val colors = mutableMapOf<Layer, Int>()
        var paints = 0

        override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
            layers[layer] = window
            if (picture != null) { colors[layer] = picture.getPixel(picture.width / 2, picture.height / 2); assertEquals(window!!.width to window.height, picture.width to picture.height) }
            paints++
        }
    }
    private val screen = Shown()

    private fun TestScope.engine(prefs: RadarPrefs = RadarPrefs(autoPlay = false, ahead = LookAhead.OFF), at: LatLon = pittsburgh, zoom: Double = 6.0): RadarEngine {
        web = FakeRadar { start + testScheduler.currentTime / 1000 }
        return RadarEngine(web, backgroundScope, StandardTestDispatcher(testScheduler)) { start + testScheduler.currentTime / 1000 }.also {
            it.screen = screen
            it.configure(prefs, Tones(0xFF6750A4.toInt(), 0xFF7D5260.toInt(), 0xFFB3261E.toInt(), dark = true))
            it.look(Viewport(at, zoom, 300f, 400f))
            it.active(true)
        }
    }

    /** One that nobody looks at. */
    private fun TestScope.resting(): RadarEngine {
        web = FakeRadar { start + testScheduler.currentTime / 1000 }
        return RadarEngine(web, backgroundScope, StandardTestDispatcher(testScheduler)) { start + testScheduler.currentTime / 1000 }.also {
            it.screen = screen
            it.configure(RadarPrefs(step = LoopStep.COARSE, ahead = LookAhead.OFF), Tones(0xFF6750A4.toInt(), 0xFF7D5260.toInt(), 0xFFB3261E.toInt(), dark = true))
        }
    }
    private fun TestScope.wait(seconds: Int) { advanceTimeBy(seconds * 1000L); runCurrent() }

    @Test fun theNewestPictureComesFirst() = runTest {
        val engine = engine()
        advanceTimeBy(1300)
        runCurrent()
        val early = engine.state.value
        assertEquals(13, early.slots.size)
        assertEquals("the newest is shown", early.newest, early.index)
        assertTrue(early.newest in early.loaded)
        assertEquals(12, early.newest)
        wait(5)
        val s = engine.state.value
        assertEquals((0..12).toSet(), s.loaded)
        assertFalse(s.loading)
        assertNull(s.problem)
        assertEquals("NOAA", s.name)
        assertTrue(screen.layers[Layer.RADAR]!!.covers(Viewport(pittsburgh, 6.0, 300f, 400f)))
        assertTrue("rain is green", (screen.colors.getValue(Layer.RADAR) shr 8 and 255) > 100)
    }

    @Test fun aLittlePanningLoadsNothing() = runTest {
        val engine = engine()
        wait(6)
        val before = web.pictures.size
        engine.look(Viewport(LatLon(40.7, -80.3), 6.1, 300f, 400f))
        wait(3)
        assertEquals(before, web.pictures.size)
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        wait(6)
        assertEquals(before * 2, web.pictures.size)
        assertEquals(13, engine.state.value.loaded.size)
    }

    @Test fun theOldPictureStaysUntilTheNewOneIsThere() = runTest {
        val engine = engine()
        wait(6)
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        advanceTimeBy(500)
        runCurrent()
        assertTrue(screen.layers[Layer.RADAR] != null)
        assertTrue(engine.state.value.loaded.isEmpty())
    }

    @Test fun otherColorsAreOnlyPaint() = runTest {
        val engine = engine()
        wait(6)
        val before = web.pictures.size
        val green = screen.colors.getValue(Layer.RADAR)
        engine.configure(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF, colors = RadarColors.OCEAN), Tones(0, 0, 0, dark = true))
        wait(1)
        assertTrue(screen.colors.getValue(Layer.RADAR) != green)
        assertEquals(before, web.pictures.size)
        engine.configure(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF, product = Product.TOPS), Tones(0, 0, 0, dark = true))
        wait(6)
        assertEquals(13, web.count("neet_v18"))
        assertEquals(Scale.KFT, engine.state.value.scale)
    }

    @Test fun newPicturesAreAddedAsTheyCome() = runTest {
        val engine = engine()
        wait(6)
        val before = web.pictures.size
        val newest = engine.state.value.slots.last().time
        wait(125)
        val s = engine.state.value
        assertTrue(s.slots.last().time > newest)
        assertEquals("stays on the newest", s.newest, s.index)
        assertTrue("only what is new", web.pictures.size - before in 2..4)
        assertEquals(13, s.loaded.size)
    }

    @Test fun rainAheadFollows() = runTest {
        val engine = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.SHORT))
        wait(12)
        val s = engine.state.value
        assertTrue(s.slots.last().ahead)
        assertEquals(12, s.newest)
        assertEquals(s.slots.size, s.loaded.size)
        engine.seek(s.slots.lastIndex)
        wait(1)
        assertEquals("the forecast is coarser", 6, screen.layers[Layer.RADAR]!!.zoom)

        web.down += "hrrr"
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        wait(12)
        assertEquals("the measured part does not depend on it", 13, engine.state.value.loaded.count { it <= engine.state.value.newest })
    }

    @Test fun whenOneServiceIsDownAnotherHelps() = runTest {
        val engine = engine()
        web.down += "opengeo"
        wait(12)
        assertEquals("RainViewer", engine.state.value.name)
        assertTrue(engine.state.value.loaded.isNotEmpty())
        assertNull(engine.state.value.problem)
    }

    /** A service that answers, but has had nothing new for an hour, is as good as down. */
    @Test fun aFrozenServiceCountsAsDown() = runTest {
        val engine = engine()
        web.late = 3600
        wait(12)
        assertEquals("RainViewer", engine.state.value.name)
    }

    @Test fun offlineIsSaidAndGotOver() = runTest {
        val engine = engine()
        web.down += "offline"
        wait(12)
        assertEquals(Problem.OFFLINE, engine.state.value.problem)
        web.down.clear()
        wait(70)
        assertNull(engine.state.value.problem)
        assertTrue(engine.state.value.loaded.isNotEmpty())
    }

    @Test fun afterAFailureItAsksAgainSoon() = runTest {
        val engine = engine()
        web.down += "offline"
        wait(5)
        assertEquals(Problem.OFFLINE, engine.state.value.problem)
        web.down.clear()
        wait(20)
        assertNull("nobody wants to wait a minute for it", engine.state.value.problem)
        assertEquals((0..12).toSet(), engine.state.value.loaded)
    }

    @Test fun playsInALoopAndSkipsWhatIsMissing() = runTest {
        val engine = engine(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF))
        wait(6)
        assertTrue(engine.state.value.playing)
        val seen = mutableSetOf<Int>()
        repeat(60) { advanceTimeBy(100); runCurrent(); seen += engine.state.value.index }
        assertEquals((0..12).toSet(), seen)
        engine.seek(4)
        assertFalse("touching the timeline stops it", engine.state.value.playing)
        wait(3)
        assertEquals(4, engine.state.value.index)
        engine.step(-1)
        assertEquals(3, engine.state.value.index)
        engine.step(-9)
        assertEquals(0, engine.state.value.index)
    }

    @Test fun playingByItselfCanBeSwitchedWhileItRuns() = runTest {
        val tones = Tones(0, 0, 0, dark = true)
        val engine = engine(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF))
        wait(6)
        assertTrue(engine.state.value.playing)
        engine.configure(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF), tones)
        assertFalse("switched off, it stops", engine.state.value.playing)
        engine.active(false)
        engine.active(true)
        wait(10)
        assertFalse("and does not start the next time", engine.state.value.playing)
        engine.configure(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF), tones)
        assertTrue("switched on, it plays", engine.state.value.playing)
        engine.pause()
        engine.configure(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF, colors = RadarColors.OCEAN), tones)
        assertFalse("other settings leave it alone", engine.state.value.playing)
    }

    @Test fun outOfSightItRests() = runTest {
        val engine = engine(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF))
        wait(6)
        engine.active(false)
        runCurrent()
        val before = web.pictures.size to engine.state.value.index
        wait(300)
        assertEquals(before, web.pictures.size to engine.state.value.index)
        engine.active(true)
        wait(10)
        assertTrue(web.pictures.size > before.first)
        assertTrue("goes on where it was playing", engine.state.value.playing)
    }

    @Test fun readsTheMap() = runTest {
        val engine = engine()
        wait(6)
        val r = engine.read(pittsburgh)!!
        assertEquals(Kind.RAIN, r.kind)
        assertEquals(30.0, r.value, 1.0)
        assertNull(engine.read(LatLon(0.0, 0.0)))
        // The strip under the timeline: how it was here in each picture.
        assertEquals(13, engine.along(pittsburgh).count { it != 0 })
    }

    @Test fun oneStationWithItsWind() = runTest {
        val engine = engine()
        wait(6)
        engine.show(Mode.Site("KPBZ", velocity = true))
        wait(8)
        val s = engine.state.value
        assertEquals("KPBZ", s.name)
        assertEquals(Scale.KNOTS, s.scale)
        assertTrue(web.count("kpbz_sr_bvel") >= 12)
        engine.show(Mode.Live)
        wait(6)
        assertEquals("NOAA", engine.state.value.name)
    }

    @Test fun cloudsAndLightningFollowTheTimeline() = runTest {
        val engine = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF, satellite = SatelliteKind.INFRARED, overlays = setOf(Overlay.LIGHTNING)))
        wait(14)
        assertTrue(web.count("goes_longwave_imagery") in 10..14)
        assertTrue(screen.layers[Layer.SATELLITE] != null)
        assertTrue(screen.layers[Layer.LIGHTNING] != null)
        engine.configure(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF, overlays = emptySet()), Tones(0, 0, 0, dark = true))
        wait(3)
        assertNull(screen.layers[Layer.SATELLITE])
        assertNull(screen.layers[Layer.LIGHTNING])
    }

    @Test fun aNewMapGetsThePictureThatWasOnTheOldOne() = runTest {
        val engine = engine()
        wait(6)
        val other = Shown()
        engine.screen = other
        wait(1)
        assertTrue(other.layers[Layer.RADAR] != null)
    }

    /** For a widget there is no map to paint on, and nobody who would look while it loads. */
    @Test fun theLoopAsPicturesOfTheirOwn() = runTest {
        val engine = resting()
        val view = Viewport(pittsburgh, 6.0, 300f, 200f)
        web.noaa = 0xFF0B880F.toInt()
        val stills = engine.stills(view)
        assertEquals(7, stills.size)
        assertEquals("from the oldest to the newest", stills.map { it.time }.sorted(), stills.map { it.time })
        assertTrue(stills.last().time > start - 180)
        assertTrue(stills.all { it.window.covers(view) && it.picture.width == it.window.width && it.picture.height == it.window.height })
        assertEquals("NOAA", stills.last().credit)
        assertEquals("each is a picture of its own", 7, stills.map { it.picture }.distinctBy { System.identityHashCode(it) }.size)
        assertTrue("rain is green", (stills.last().picture.getPixel(150, 100) shr 8 and 255) > 100)
        assertEquals("the map has nothing to do with it", 0, screen.paints)
    }

    @Test fun onlyTheNewestPicture() = runTest {
        val stills = resting().stills(Viewport(pittsburgh, 6.0, 300f, 200f), newest = true)
        assertTrue(stills.single().time > start - 180)
        assertEquals(1, web.count("conus_bref_qcd"))
    }

    @Test fun aMissingPictureIsLeftOutOfTheLoop() = runTest {
        val engine = resting()
        web.down += Instant.ofEpochSecond(start / 600 * 600 - 1800).toString().removeSuffix("Z")
        assertEquals(6, engine.stills(Viewport(pittsburgh, 6.0, 300f, 200f)).size)
    }

    @Test fun withoutAConnectionThereAreNoPictures() = runTest {
        val engine = resting()
        web.down += "offline"
        assertTrue(runCatching { engine.stills(Viewport(pittsburgh, 6.0, 300f, 200f)) }.exceptionOrNull() is IOException)
    }
}
