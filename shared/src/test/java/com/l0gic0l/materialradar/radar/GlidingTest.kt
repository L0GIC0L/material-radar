package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The loop as a movement instead of a row of pictures. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class GlidingTest {
    private val start = 1797985200L
    private val home = Viewport(LatLon(40.44, -80.0), 6.0, 300f, 400f)
    private val tones = Tones(0xFF6750A4.toInt(), 0xFF7D5260.toInt(), 0xFFB3261E.toInt(), dark = true)
    private lateinit var web: FakeRadar

    /** A picture as it came to the map: when, for which part of the world, where the storm is in pixels of level 7, and where the loop was. */
    private class Shot(val at: Long, val layer: Layer, val window: MapWindow, val storm: Double, val position: Float, val index: Int)

    private inner class Film(private val test: TestScope, private val slow: Long = 0) : Screen {
        val shots = mutableListOf<Shot>()
        lateinit var engine: RadarEngine

        /** The last picture of the rain. All of them would be gigabytes. */
        var last = IntArray(0)
        val rain get() = shots.filter { it.layer == Layer.RADAR }

        override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
            if (picture == null || window == null) return
            val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
            var sum = 0L
            var count = 0
            for (i in pixels.indices) if (pixels[i] ushr 24 > 100) { sum += i % picture.width; count++ }
            val times = (1 shl 20) / (1 shl 13 + window.zoom).toDouble()
            shots += Shot(test.testScheduler.currentTime, layer, window, if (count == 0) Double.NaN else (window.x + sum / count.toDouble() + 0.5) * times, engine.at.value, engine.state.value.index)
            if (layer == Layer.RADAR) last = pixels
        }

        override suspend fun drawn() = delay(slow)
    }

    private fun TestScope.engine(prefs: RadarPrefs = RadarPrefs(ahead = LookAhead.OFF), slow: Long = 0): Pair<RadarEngine, Film> {
        val clock = { start + testScheduler.currentTime / 1000 }
        web = FakeRadar(clock).also { it.storm = start }
        val film = Film(this, slow)
        val engine = RadarEngine(web, backgroundScope, StandardTestDispatcher(testScheduler), display = FakeDisplay({ testScheduler.currentTime }), clock = clock)
        film.engine = engine
        engine.screen = film
        engine.configure(prefs, tones)
        engine.look(home)
        engine.active(true)
        return engine to film
    }
    private fun TestScope.pass(ms: Long) { advanceTimeBy(ms); runCurrent() }

    /** Lets time pass until something [is] so, but not forever. */
    private fun TestScope.until(what: String, step: Long = 5, most: Long = 30_000, `is`: () -> Boolean) {
        val from = testScheduler.currentTime
        while (!`is`()) { if (testScheduler.currentTime - from > most) fail("not in ${most / 1000} s: $what"); pass(step) }
    }

    /** Lets time pass until the loop has just begun again. */
    private fun TestScope.toTheStart(engine: RadarEngine) {
        until("the end") { engine.state.value.index == engine.state.value.slots.lastIndex }
        until("the start") { engine.state.value.index == 0 }
    }

    /** Where the storm is at a [time], in pixels of level 7. */
    private fun storm(time: Double) = com.l0gic0l.materialradar.core.Mercator.x(-80.0) * (256 shl 7) + (time - start) / 300 * FakeRadar.PACE

    @Test fun aStormGlidesWhileTheLoopPlays() = runTest {
        val (engine, film) = engine()
        pass(8000)
        toTheStart(engine)
        pass(400)
        film.shots.clear()
        pass(1000)
        val shots = film.rain
        assertTrue("${shots.size} pictures in a second", shots.size in 27..32)
        val steps = shots.zipWithNext { a, b -> b.storm - a.storm }
        assertTrue("always on, never far, and evenly: ${steps.map { (it * 10).roundToInt() / 10.0 }}", steps.all { it in 0.2..3.2 })
        assertEquals("the map need not be told of another place each time", 1, shots.map { it.window }.toSet().size)
        for (s in shots) {
            val slots = engine.state.value.slots
            val i = s.position.toInt()
            val time = slots[i].time + (s.position - i) * (slots.getOrElse(i + 1) { slots[i] }.time - slots[i].time).toDouble()
            assertEquals("where a storm is at that time", storm(time), s.storm, 1.0)
        }
    }

    /** The end is where one wants to look. On the way there nothing stops. */
    @Test fun itRestsAtTheEndAlone() = runTest {
        val (engine, film) = engine(RadarPrefs(ahead = LookAhead.SHORT))
        pass(14_000)
        val (newest, last) = engine.state.value.let { it.newest to it.slots.lastIndex }
        assertTrue(last > newest)
        film.shots.clear()
        /** The longest it has stayed at each place, in two rounds. */
        val stays = mutableMapOf<Float, Int>()
        var stay = 0
        repeat(1200) {
            val before = engine.at.value
            pass(10)
            stay = if (engine.at.value == before) stay + 10 else 0
            stays.merge(before, stay, ::maxOf)
        }
        assertTrue("a while at the end: ${stays[last.toFloat()]}", stays.getValue(last.toFloat()) >= 1100)
        // At the start it stays while the end fades into it.
        val others = stays.filter { (at, ms) -> at != 0f && at != last.toFloat() && ms > 40 }
        assertTrue("and nowhere else: $others", others.isEmpty())
        val windows = film.rain.map { it.window }.toSet()
        assertEquals("the forecast is painted for the same part of the map", 1, windows.size)
    }

    /** The storms do not stop where the radar ends, nor do they hurry: they go on as they went, while they fade into those of the forecast. */
    @Test fun atTheSamePaceIntoTheForecast() = runTest {
        val (engine, film) = engine(RadarPrefs(ahead = LookAhead.SHORT))
        pass(14_000)
        toTheStart(engine)
        until("under way") { engine.at.value > 1 }
        film.shots.clear()
        val newest = engine.state.value.newest
        until("the forecast") { engine.at.value >= newest + 1 }
        val on = film.rain.filter { it.position < newest + 1 }
        val minutes = engine.state.value.slots.let { (it[newest + 1].time - it[newest].time) / 60.0 }
        assertEquals("one picture for each minute on the way there", minutes, on.count { it.position > newest }.toDouble(), 1.0)
        val waits = on.zipWithNext { a, b -> b.at - a.at }
        assertTrue("without a stop: $waits", waits.all { it in 30..70 })
        val steps = on.zipWithNext { a, b -> b.storm - a.storm }
        assertTrue("and evenly: ${steps.map { (it * 10).roundToInt() / 10.0 }}", steps.all { it in 0.2..3.2 })
    }

    @Test fun theEndFadesIntoTheBeginning() = runTest {
        val (engine, film) = engine()
        pass(8000)
        until("the end") { engine.at.value == 12f }
        pass(200)
        film.shots.clear()
        until("the start") { engine.at.value in 0.5f..1f }
        val slots = engine.state.value.slots
        val back = film.rain.takeWhile { it.position == 12f || it.position == 0f }
        assertTrue("${back.size} pictures", back.size in 7..10)
        assertTrue("in no more than a third of a second", back.last().at - back.first().at in 200..334)
        assertTrue("from there to here: ${back.map { it.storm.roundToInt() }}", back.zipWithNext().all { (a, b) -> b.storm < a.storm + 0.1 })
        assertEquals(storm(slots.last().time.toDouble()), back.first().storm, 40.0)
        assertEquals(storm(slots.first().time.toDouble()), back.last().storm, 3.0)
    }

    /** The pictures of the forecast come when the loop already plays. On its way back it shows no storm that nobody has seen yet. */
    @Test fun whatJoinsWhileItFadesIsNotInThePicture() = runTest {
        var during = 0
        for (late in 1100L..1500L step 40) {
            val (engine, film) = engine(RadarPrefs(ahead = LookAhead.SHORT))
            web.slow["tile.py"] = late
            until("it plays") { engine.state.value.playing }
            val newest = engine.state.value.newest
            film.shots.clear()
            until("somewhere else") { engine.at.value != newest.toFloat() }
            // Those that were there in time are played first.
            if (engine.at.value == 0f) {
                val came = engine.state.value.loaded.any { it > newest }
                until("under way") { engine.at.value > 0.5f }
                if (came) during++
                val farthest = film.rain.maxOf { it.storm }
                assertEquals("$late ms", storm(engine.state.value.slots[newest].time.toDouble()), farthest, 3.0)
            }
            engine.active(false)
        }
        assertTrue("$during times they came while it faded", during > 1)
    }

    /** A forecast for eighteen hours would take forever at the pace of what was measured. */
    @Test fun theForecastGoesByInSteps() = runTest {
        for (ahead in listOf(LookAhead.SHORT, LookAhead.LONG)) {
            val (engine, _) = engine(RadarPrefs(ahead = ahead))
            pass(20_000)
            val s = engine.state.value
            until("the radar") { engine.at.value < s.newest }
            until("the forecast") { engine.at.value >= s.newest + 1 }
            val from = testScheduler.currentTime
            until("the end") { engine.at.value == s.slots.lastIndex.toFloat() }
            val each = (testScheduler.currentTime - from) / (s.slots.lastIndex - s.newest - 1).toDouble()
            assertEquals("${ahead.label}, ${s.slots.lastIndex - s.newest} pictures", 1000 / 6.0, each, 10.0)
            engine.active(false)
        }
    }

    /** The storms of a forecast are not where those on the radar go. These go on, and fade into the others; they are not dragged over there. */
    @Test fun intoTheForecast() = runTest {
        val (engine, film) = engine(RadarPrefs(ahead = LookAhead.SHORT))
        web.astray = 30.0
        pass(14_000)
        val newest = engine.state.value.newest
        val slots = engine.state.value.slots
        until("the radar") { engine.at.value < newest }
        until("halfway") { engine.at.value > newest + 0.5f }
        val shot = film.rain.last()
        assertTrue("${shot.position}", shot.position in newest + 0.35f..newest + 0.65f)
        assertEquals(7, shot.window.zoom)
        val x = storm(slots[newest].time + (shot.position - newest) * (slots[newest + 1].time - slots[newest].time).toDouble()) - shot.window.x
        val y = (com.l0gic0l.materialradar.core.Mercator.y(40.44) * (256 shl 7)).roundToInt() - shot.window.y

        /** The middle of what there is of a storm so far south of where it goes. */
        fun middle(south: Int) = (0 until shot.window.width).filter { film.last[(y + south) * shot.window.width + it] ushr 24 > 40 }.also { assertTrue("something $south south", it.isNotEmpty()) }.average() + 0.5
        // Each has a part where the other does not reach.
        assertEquals("it goes on as it went", x, middle(-16), 1.5)
        assertEquals("the other one keeps up with it", x, middle(46), 1.5)
    }

    /** Whoever wants to see the squares of the model gets them, however fine the picture is that they are painted on. */
    @Test fun squaresStaySquares() = runTest {
        fun squares(p: IntArray, w: Int) = (0 until p.size / w step 2).all { y -> (0 until w step 2).all { x -> val i = y * w + x; p[i] == p[i + 1] && p[i] == p[i + w] && p[i] == p[i + w + 1] } }
        for (smooth in listOf(true, false)) {
            val (engine, film) = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.SHORT, smooth = smooth))
            pass(12_000)
            engine.seek(engine.state.value.newest + 2)
            pass(500)
            val window = film.rain.last().window
            assertEquals(7, window.zoom)
            assertTrue("there is something to see", film.last.any { it ushr 24 > 100 })
            assertEquals(!smooth, squares(film.last, window.width))
            engine.active(false)
        }
    }

    /** However many pictures an hour has, it goes by as fast. */
    @Test fun morePicturesDoNotMakeItLonger() = runTest {
        suspend fun hour(step: LoopStep): Long {
            val (engine, _) = engine(RadarPrefs(ahead = LookAhead.OFF, step = step))
            pass(12_000)
            toTheStart(engine)
            val from = testScheduler.currentTime
            until("the end", 10) { engine.state.value.index == engine.state.value.slots.lastIndex }
            engine.active(false)
            return testScheduler.currentTime - from
        }
        val times = LoopStep.entries.associateWith { hour(it) }
        assertTrue("$times", times.values.max() < times.values.min() * 1.2)
        assertTrue("about two seconds: $times", times.getValue(LoopStep.NORMAL) in 1600..2400)
    }

    @Test fun halted() = runTest {
        val (engine, film) = engine()
        pass(8000)
        toTheStart(engine)
        until("somewhere in between") { engine.at.value.let { it - it.toInt() in 0.2f..0.4f } }
        val was = engine.at.value
        engine.pause()
        assertFalse(engine.state.value.playing)
        pass(400)
        assertEquals("to the next real picture, not back", was.toInt() + 1f, engine.at.value, 0f)
        assertEquals(engine.at.value.toInt(), engine.state.value.index)
        val slot = engine.state.value.slot!!
        assertEquals(storm(slot.time.toDouble()), film.rain.last().storm, 0.6)
        val before = film.shots.size
        pass(3000)
        assertEquals("then nothing moves", before, film.shots.size)
        engine.play()
        pass(200)
        assertTrue("and goes on from there", engine.at.value in was + 0.5f..was + 2.5f)
    }

    @Test fun aFingerIsFollowedInBetween() = runTest {
        val (engine, film) = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF))
        pass(6000)
        film.shots.clear()
        for (i in 0..60) { engine.scrub(4f + i / 20f); pass(16) }
        val places = film.rain.map { it.storm }
        assertTrue("${places.size} pictures", places.size > 40)
        assertTrue("$places", places.zipWithNext().drop(3).all { (a, b) -> b - a in 0.0..2.0 })
        engine.scrub(5.4f)
        pass(50)
        val slots = engine.state.value.slots
        assertEquals("what is written is the nearest picture", 5, engine.state.value.index)
        assertEquals(storm(slots[5].time + 0.4 * (slots[6].time - slots[5].time)), film.rain.last().storm, 1.0)
        engine.release()
        assertEquals(5, engine.state.value.index)
        pass(300)
        assertEquals("lifted, it goes to the nearest real picture", 5f, engine.at.value, 0f)
        assertEquals(storm(slots[5].time.toDouble()), film.rain.last().storm, 0.6)
        engine.scrub(-3f)
        assertEquals(0f, engine.at.value, 0f)
        engine.scrub(99f)
        assertEquals(12f, engine.at.value, 0f)
    }

    @Test fun oneStepIsAGlideToo() = runTest {
        val (engine, film) = engine(RadarPrefs(autoPlay = false, ahead = LookAhead.OFF))
        pass(6000)
        engine.seek(6)
        pass(500)
        film.shots.clear()
        engine.step(-1)
        assertEquals("the time changes at once", 5, engine.state.value.index)
        pass(400)
        assertEquals(5f, engine.at.value, 0f)
        assertTrue("${film.rain.size}", film.rain.size in 4..9)
        assertTrue(film.rain.zipWithNext().all { (a, b) -> b.storm < a.storm })
        film.shots.clear()
        engine.seek(12)
        pass(400)
        assertEquals("far away there is no use in going through all that lies between", 12f, engine.at.value, 0f)
        assertTrue("${film.rain.size}", film.rain.size <= 2)
    }

    /** Every two minutes there is a new picture and the oldest goes. That must not be seen in the movement, wherever the loop is then. */
    @Test fun newPicturesDoNotDisturbIt() = runTest {
        val (engine, film) = engine()
        pass(8000)
        val first = engine.state.value.slots.last().time
        for (way in listOf(0.3, 0.7)) {
            until("it looks for new ones", 100, 70_000) { engine.state.value.loading }
            until("it has them") { !engine.state.value.loading }
            // It does so again in a minute. By then the loop is to be on its way from the sixth picture to the next.
            engine.seek(0)
            pass(60_000 - ((5 + way) * 1000 / 6).toLong())
            engine.play()
            film.shots.clear()
            pass(1500)
            assertFalse(engine.state.value.loading)
            val steps = film.rain.zipWithNext { a, b -> b.storm - a.storm }
            assertTrue("${steps.size}", steps.size > 40)
            assertTrue("$way: ${steps.map { (it * 10).roundToInt() / 10.0 }}", steps.all { it in 0.2..3.2 })
        }
        assertTrue(engine.state.value.slots.last().time > first)
    }

    @Test fun cloudsGlideAsWell() = runTest {
        val (engine, film) = engine(RadarPrefs(ahead = LookAhead.OFF, satellite = SatelliteKind.INFRARED))
        pass(12_000)
        toTheStart(engine)
        pass(300)
        film.shots.clear()
        pass(1000)
        val clouds = film.shots.filter { it.layer == Layer.SATELLITE }
        assertTrue("${clouds.size}", clouds.size > 25)
        assertTrue(clouds.zipWithNext().all { (a, b) -> b.storm - a.storm in 0.0..3.5 })
        val rain = film.rain
        for (c in clouds) assertEquals("clouds and rain keep together", rain.minBy { abs(it.position - c.position) }.storm, c.storm, 3.0)
    }

    /** A map that cannot keep up gets fewer pictures, and the loop takes no longer. */
    @Test fun onASlowMap() = runTest {
        val (engine, film) = engine(slow = 120)
        pass(12_000)
        toTheStart(engine)
        until("under way, after the end has faded into the start") { engine.at.value > 0 }
        film.shots.clear()
        val from = testScheduler.currentTime
        until("the end", 10) { engine.state.value.index == engine.state.value.slots.lastIndex }
        assertTrue("${testScheduler.currentTime - from} ms", testScheduler.currentTime - from in 1600..2400)
        assertTrue("${film.rain.size} pictures", film.rain.size in 10..20)
        for (s in film.rain) assertEquals("each where it belongs", (s.position * 100).roundToInt() / 100.0, (s.storm - film.rain.first().storm) / FakeRadar.PACE + film.rain.first().position, 0.6)
    }

    @Test fun hoppingFromPictureToPictureIsStillAChoice() = runTest {
        val (engine, film) = engine(RadarPrefs(ahead = LookAhead.OFF, glide = false))
        pass(8000)
        toTheStart(engine)
        film.shots.clear()
        while (engine.state.value.index < 10) { pass(10); assertEquals(engine.state.value.index.toFloat(), engine.at.value, 0f) }
        assertTrue("one for each: ${film.rain.size}", film.rain.size in 9..11)
        engine.scrub(4.4f)
        assertEquals(4f, engine.at.value, 0f)
        engine.scrub(4.6f)
        assertEquals(5f, engine.at.value, 0f)
        engine.release()
        pass(300)
        assertEquals(5f, engine.at.value, 0f)
    }
}
