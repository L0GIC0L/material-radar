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
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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

        /** How often the rain was taken off the map. */
        var blinks = 0

        override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
            if (picture == null && layer == Layer.RADAR && layers[layer] != null) blinks++
            layers[layer] = window
            if (picture != null) { colors[layer] = picture.getPixel(picture.width / 2, picture.height / 2); assertEquals(window!!.width to window.height, picture.width to picture.height) }
            paints++
        }
    }
    private val screen = Shown()

    /** Keeps an answer for as long as it may be kept, as the cache on disk does. */
    private class Keeping(private val web: Web, private val now: () -> Long) : Web {
        private val kept = mutableMapOf<String, Pair<Long, ByteArray>>()
        override suspend fun bytes(url: String, maxAge: Int): ByteArray =
            kept[url]?.takeIf { now() < it.first }?.second ?: web.bytes(url, maxAge).also { kept[url] = now() + maxAge to it }
    }

    private fun TestScope.engine(prefs: RadarPrefs = RadarPrefs(autoPlay = false, ahead = LookAhead.OFF), at: LatLon = pittsburgh, zoom: Double = 6.0, keeping: Boolean = false): RadarEngine {
        val clock = { start + testScheduler.currentTime / 1000 }
        web = FakeRadar(clock)
        return RadarEngine(if (keeping) Keeping(web, clock) else web, backgroundScope, StandardTestDispatcher(testScheduler), display = FakeDisplay({ testScheduler.currentTime })) { start + testScheduler.currentTime / 1000 }.also {
            it.screen = screen
            it.configure(prefs, Tones(0xFF6750A4.toInt(), 0xFF7D5260.toInt(), 0xFFB3261E.toInt(), dark = true))
            it.look(Viewport(at, zoom, 300f, 400f))
            it.active(true)
        }
    }

    /** One that nobody looks at. */
    private fun TestScope.resting(): RadarEngine {
        web = FakeRadar { start + testScheduler.currentTime / 1000 }
        return RadarEngine(web, backgroundScope, StandardTestDispatcher(testScheduler), display = FakeDisplay({ testScheduler.currentTime })) { start + testScheduler.currentTime / 1000 }.also {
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

    /** Whoever reads from the pictures goes by this to know when to read again. */
    @Test fun whatCanBeReadHasAnEdition() = runTest {
        val engine = engine()
        advanceTimeBy(500)
        runCurrent()
        assertTrue("some are still on their way", engine.state.value.loaded.size in 1..12)
        var last = engine.state.value.edition
        fun again(why: String) { assertTrue(why, engine.state.value.edition > last); last = engine.state.value.edition }
        wait(5)
        again("more pictures came")
        val greens = engine.along(pittsburgh)
        engine.configure(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF, colors = RadarColors.OCEAN), Tones(0, 0, 0, dark = true))
        again("they have other colors")
        assertTrue(engine.along(pittsburgh) != greens)
        engine.seek(3)
        assertEquals("they are the same ones", last, engine.state.value.edition)
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        advanceTimeBy(500)
        runCurrent()
        again("they are about another part of the world")
        web.down += "GetMap"
        wait(6)
        again("some did not come")
    }

    /** A picture that shows only a part of the map is better than none, and still true. */
    @Test fun whatCannotBeReplacedStays() = runTest {
        val engine = engine()
        wait(6)
        web.down += "GetMap"
        engine.look(Viewport(LatLon(39.5, -82.0), 5.0, 300f, 400f))
        wait(8)
        val wide = engine.state.value
        assertEquals("none of the new ones came", emptySet<Int>(), wide.loaded)
        assertEquals(Problem.BUSY, wide.problem)
        assertNotNull(screen.layers[Layer.RADAR])
        assertTrue(wide.index in wide.seen)
        assertEquals(Kind.RAIN, engine.read(pittsburgh)?.kind)

        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        wait(8)
        assertEquals(Problem.BUSY, engine.state.value.problem)
        assertEquals("they are far from here", emptySet<Int>(), engine.state.value.seen)
        web.down.clear()
        wait(20)
        assertNull("nobody wants to wait a minute for it", engine.state.value.problem)
        assertEquals((0..12).toSet(), engine.state.value.seen)
    }

    @Test fun offlineSomewhereElseThereIsNothingToSee() = runTest {
        val engine = engine()
        wait(6)
        assertEquals((0..12).toSet(), engine.state.value.seen)
        web.down += "offline"
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        wait(6)
        assertEquals(Problem.OFFLINE, engine.state.value.problem)
        assertEquals(emptySet<Int>(), engine.state.value.seen)
        engine.look(Viewport(pittsburgh, 6.0, 300f, 400f))
        wait(6)
        assertEquals("back home the last ones still do", (0..12).toSet(), engine.state.value.seen)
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
        assertEquals("the model is coarser than the map, but not its picture", 7, screen.layers[Layer.RADAR]!!.zoom)

        web.down += "hrrr"
        engine.look(Viewport(LatLon(33.0, -97.0), 6.0, 300f, 400f))
        wait(12)
        assertEquals("the measured part does not depend on it", 13, engine.state.value.loaded.count { it <= engine.state.value.newest })
    }

    /** Every hour there is a new run of the model, and pictures are kept for longer than that. */
    @Test fun anHourLaterTheForecastIsThatOfTheNewRun() = runTest {
        val engine = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.SHORT), keeping = true)
        web.storm = start
        /** When the storm is said to be where it gets within two hours. */
        fun due() = engine.state.value.let { s -> s.slots.zip(engine.along(LatLon(40.44, -77.89))).filter { (slot, color) -> slot.ahead && color != 0 }.map { it.first.time - start } }
        wait(12)
        val said = due()
        assertTrue("$said", said.isNotEmpty() && said.all { it in 6000..8400 })
        wait(3600)
        assertEquals(said, due())
    }

    /** The forecast and the clouds come from other services, which at times take half a minute to say anything. */
    @Test fun theRadarWaitsForNobodyElse() = runTest {
        val engine = engine(RadarPrefs(ahead = LookAhead.SHORT, satellite = SatelliteKind.INFRARED))
        web.slow += mapOf("refd_1080.json" to 25_000L, "satellite/wms?service=WMS&version=1.3.0&request=GetCap" to 20_000L)
        wait(6)
        val s = engine.state.value
        assertEquals((0..12).toSet(), s.loaded)
        assertTrue(s.playing)
        assertNull(screen.layers[Layer.SATELLITE])
        wait(30)
        assertTrue("whoever is late joins in", engine.state.value.slots.last().ahead)
        assertNotNull(screen.layers[Layer.SATELLITE])
        assertTrue(engine.state.value.playing)
    }

    /** One run of the model reaches so far ahead that it does for the hours until its service is back. */
    @Test fun theForecastOutlastsItsService() = runTest {
        val engine = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.SHORT))
        fun ahead() = engine.state.value.let { s -> s.loaded.count { s.slots[it].ahead } }
        wait(72)
        assertTrue(ahead() > 10)
        web.slow["refd_1080.json"] = 25_000
        var least = 99
        repeat(60) { wait(1); least = minOf(least, ahead()) }
        assertTrue("$least", least > 10)
        assertEquals("a new picture of the radar does not wait for it", start + 120, engine.state.value.let { it.slots[it.newest].time })
        web.down += "mesonet"
        wait(130)
        assertTrue(ahead() > 10)
        assertNull(engine.state.value.problem)
    }

    /** Nor does it wait for their pictures, which may all take their time. */
    @Test fun newPicturesDoNotWaitForThoseOfTheForecast() = runTest {
        val engine = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.SHORT))
        web.slow["tile.py"] = 40_000
        wait(6)
        assertEquals((0..12).toSet(), engine.state.value.loaded)
        assertTrue("the rest is on its way", engine.state.value.loading)
        repeat(3) {
            wait(120)
            val s = engine.state.value
            assertTrue("round $it", s.slots[s.newest].time >= start + 120 * (it + 1) && s.newest in s.loaded)
        }
        assertTrue("and comes in the end", engine.state.value.let { s -> s.loaded.count { s.slots[it].ahead } } > 10)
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
        assertTrue("there is a picture of it", engine.covers(pittsburgh))
        assertFalse("nobody knows what falls there", engine.covers(LatLon(0.0, 0.0)))
        // The strip under the timeline: how it was here in each picture.
        assertEquals(13, engine.along(pittsburgh).count { it != 0 })
    }

    private val still = RadarPrefs(autoPlay = false, ahead = LookAhead.OFF)
    private fun near(zoom: Double, at: LatLon = pittsburgh) = Viewport(at, zoom, 300f, 400f)

    @Test fun closeUpTheNearestStationShowsMore() = runTest {
        val engine = engine(zoom = 7.0)
        wait(8)
        val s = engine.state.value
        assertEquals("KPBZ", s.name)
        assertEquals(listOf("NOAA KPBZ"), s.credits)
        assertNull(s.problem)
        assertEquals((0..s.slots.lastIndex).toSet(), s.loaded)
        assertTrue("${s.slots.size}", s.slots.size in 11..13)
        assertTrue("at the times of its scans", s.slots.all { it.time % 300 == 80L })
        assertEquals("what the station says", 36.0, engine.read(pittsburgh)!!.value, 1.0)
        assertEquals(Kind.RAIN, engine.read(pittsburgh)!!.kind)
        engine.look(near(9.3))
        wait(8)
        assertEquals("a quarter of a kilometer is a pixel of level 10", 10, screen.layers[Layer.RADAR]!!.zoom)
        assertEquals(36.0, engine.read(pittsburgh)!!.value, 1.0)
    }

    @Test fun whileTheSharpPicturesLoadTheOthersStay() = runTest {
        val engine = engine()
        wait(6)
        engine.seek(5)
        wait(1)
        val time = engine.state.value.slot!!.time
        engine.look(near(7.2))
        repeat(100) {
            advanceTimeBy(100)
            runCurrent()
            assertTrue("after ${it * 100} ms", screen.layers[Layer.RADAR] != null && engine.read(pittsburgh) != null)
        }
        assertEquals(0, screen.blinks)
        assertEquals("KPBZ", engine.state.value.name)
        assertEquals("the same place on the timeline", time.toDouble(), engine.state.value.slot!!.time.toDouble(), 150.0)
        assertEquals(36.0, engine.read(pittsburgh)!!.value, 1.0)
        // And back out again.
        engine.look(near(6.0))
        repeat(100) { advanceTimeBy(100); runCurrent(); assertTrue(engine.read(pittsburgh) != null) }
        assertEquals(0, screen.blinks)
        assertEquals("NOAA", engine.state.value.name)
        assertEquals(30.0, engine.read(pittsburgh)!!.value, 1.0)
    }

    @Test fun theLoopGoesOnPlayingWhileItGetsSharper() = runTest {
        val engine = engine(RadarPrefs(autoPlay = true, ahead = LookAhead.OFF))
        wait(6)
        engine.look(near(7.2))
        val seen = mutableSetOf<Int>()
        repeat(80) { advanceTimeBy(100); runCurrent(); seen += engine.state.value.index }
        assertTrue(engine.state.value.playing)
        assertTrue("$seen", seen.size >= 11)
        assertEquals(0, screen.blinks)
    }

    @Test fun aNewPictureReplacesTheLastWithoutABlink() = runTest {
        val engine = engine()
        wait(6)
        val newest = engine.state.value.slot!!.time
        repeat(300) { advanceTimeBy(1000); runCurrent() }
        assertTrue(engine.state.value.slot!!.time > newest)
        assertEquals(0, screen.blinks)
    }

    /** A new scan is shown at once, together with the newest mosaic there is, and changes to the one that fits it best when that is out. */
    @Test fun aNewScanGetsItsOwnMosaicLater() = runTest {
        val engine = engine(zoom = 7.0)
        fun mosaics(vararg seconds: Long) = seconds.map { s -> web.pictures.count { "layers=conus_bref_qcd&" in it && Instant.ofEpochSecond(start + s).toString().removeSuffix("Z") in it } }
        fun shown() = engine.state.value.let { it.index in it.loaded && it.slot!!.time == start + 380 }
        wait(8)
        repeat(480) { if (!shown()) wait(1); assertTrue("after ${it + 9} s", engine.read(pittsburgh) != null) }
        assertEquals("not without the newest mosaic, not waiting for the next", listOf(1, 0), mosaics(360, 480))
        repeat(120) { if (mosaics(480) == listOf(0) || !shown()) wait(1); assertTrue(engine.read(pittsburgh) != null) }
        assertEquals(listOf(1, 1), mosaics(360, 480))
        assertTrue("still the same scan", shown())
        assertEquals(36.0, engine.read(pittsburgh)!!.value, 1.0)
        assertEquals(0, screen.blinks)
    }

    /** While it loads, a neighbor may stand in. In the end an echo from another time would be wrong. */
    @Test fun whatIsMissingInTheEndIsNotReplaced() = runTest {
        val engine = engine()
        web.down += Instant.ofEpochSecond(start / 300 * 300 - 1800).toString().removeSuffix("Z")
        wait(12)
        val missing = (0..12).single { it !in engine.state.value.loaded }
        engine.seek(missing)
        wait(1)
        assertNull(engine.read(pittsburgh))
        assertFalse(engine.covers(pittsburgh))
        assertFalse(missing in engine.state.value.seen)
        assertNull(screen.layers[Layer.RADAR])
        engine.play()
        val seen = mutableSetOf<Int>()
        repeat(60) { advanceTimeBy(100); runCurrent(); seen += engine.state.value.index }
        assertEquals((0..12).toSet() - missing, seen - missing)
        assertFalse("it is skipped from then on", (0 until 60).any { advanceTimeBy(100); runCurrent(); engine.state.value.index == missing })
    }

    @Test fun aSilentStationIsPassedOver() = runTest {
        val engine = engine(zoom = 7.0)
        web.silent = 3600
        wait(8)
        assertEquals("NOAA", engine.state.value.name)
        assertEquals(30.0, engine.read(pittsburgh)!!.value, 1.0)
        val before = web.pictures.size
        engine.look(Viewport(LatLon(40.46, -80.02), 7.0, 300f, 400f))
        wait(4)
        assertEquals("a small step does not load it all again", before, web.pictures.size)
    }

    @Test fun withoutTheStationsTheMosaicIsLeft() = runTest {
        val engine = engine(zoom = 7.0)
        web.down += "/kpbz/"
        wait(8)
        assertEquals("NOAA", engine.state.value.name)
        assertNull(engine.state.value.problem)
        web.down += "opengeo"
        engine.look(near(7.0, LatLon(33.0, -97.0)))
        wait(12)
        assertEquals("RainViewer", engine.state.value.name)
    }

    @Test fun theNextStationTakesOver() = runTest {
        val engine = engine(zoom = 7.0)
        wait(8)
        engine.look(near(7.0, LatLon(39.0, -77.5)))
        wait(8)
        assertEquals("KLWX", engine.state.value.name)
        assertEquals((0..engine.state.value.slots.lastIndex).toSet(), engine.state.value.loaded)
        assertEquals(36.0, engine.read(LatLon(39.0, -77.5))!!.value, 1.0)
    }

    @Test fun sharperIsAChoice() = runTest {
        val engine = engine(still.copy(sharp = false), zoom = 7.0)
        wait(8)
        assertEquals("NOAA", engine.state.value.name)
        assertEquals(0, web.count("_sr_bref"))
        engine.configure(still, Tones(0, 0, 0, dark = true))
        wait(8)
        assertEquals("KPBZ", engine.state.value.name)
        assertTrue(web.count("kpbz_sr_bref") in 11..13)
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
