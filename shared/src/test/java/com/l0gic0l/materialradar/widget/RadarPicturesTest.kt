package com.l0gic0l.materialradar.widget

import android.app.Application
import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.radar.FakeRadar
import com.l0gic0l.materialradar.radar.Tones
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class RadarPicturesTest {
    @get:Rule val folder = TemporaryFolder()
    private val start = 1797985200L
    private val scene = Scene(LatLon(40.44, -80.0), 6.7, 300, 200, loop = true, dark = true, style = "a style", radar = RadarPrefs(), tones = Tones(-1, -1, -1, dark = true))
    private lateinit var web: FakeRadar
    private var maps = 0
    private var broken = false

    private fun TestScope.pictures(): RadarPictures {
        val now = { start + testScheduler.currentTime / 1000 }
        if (!::web.isInitialized) web = FakeRadar(now)
        val dispatcher = StandardTestDispatcher(testScheduler)
        return RadarPictures(folder.root, web, { _, view, scale -> maps++; if (broken) awaitCancellation() else Bitmap.createBitmap((view.width * scale).toInt(), (view.height * scale).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF102030.toInt()) } }, dispatcher, dispatcher, now)
    }
    private suspend fun RadarPictures.make(scene: Scene = this@RadarPicturesTest.scene, force: Boolean = false) = make(7, scene, density = 2f, limit = 12_000_000, force = force)

    @Test fun aMapAndTheLastHour() = runTest {
        val p = pictures()
        assertNull(p.read(7))
        assertTrue(p.make())
        // As it is after the app was gone.
        val strip = pictures().read(7)!!
        assertEquals(600 to 400, strip.map!!.width to strip.map!!.height)
        assertEquals(0xFF102030.toInt(), strip.map!!.getPixel(10, 10))
        assertEquals(7, strip.frames.size)
        assertEquals(strip.frames.map { it.time }.sorted(), strip.frames.map { it.time })
        for (f in strip.frames) assertEquals(300 to 200, f.picture.width to f.picture.height)
        val color = strip.frames.last().picture.getPixel(150, 100)
        assertTrue("rain is green, and lets the map shine through", (color shr 8 and 255) > 100 && color ushr 24 in 200..230)
        assertTrue(strip.dark)
        assertEquals("NOAA", strip.credit)
        assertEquals("in the background no more data is spent than such a small picture needs", 0, web.count("_sr_bref"))
    }

    @Test fun onlyTheNewestWhenItIsNotToPlay() = runTest {
        val p = pictures()
        p.make(scene.copy(loop = false))
        assertEquals(1, p.read(7)!!.frames.size)
    }

    @Test fun keepsWhatItHasWhileTheRadarIsDown() = runTest {
        val p = pictures()
        p.make()
        advanceTimeBy(1_800_000)
        web.down += "offline"
        assertFalse(p.make())
        assertEquals(7, p.read(7)!!.frames.size)
        web.down.clear()
        val before = p.read(7)!!.frames.last().time
        assertTrue(p.make())
        assertTrue("then the loop goes on", p.read(7)!!.frames.last().time > before)
        assertEquals("and what is over is gone", 7, folder.root.resolve("7").listFiles()!!.count { it.name[0].isDigit() })
    }

    /** Rain from somewhere else would be worse than none. */
    @Test fun neverShowsAnotherPlace() = runTest {
        val p = pictures()
        p.make()
        web.down += "offline"
        assertFalse(p.make(scene.copy(at = LatLon(25.77, -80.19))))
        assertEquals(emptyList<Any>(), p.read(7)?.frames.orEmpty())
    }

    /** For whoever draws them without having asked for them. */
    @Test fun saysWhetherTheyAreOfWhatIsWanted() = runTest {
        val p = pictures()
        assertNull(p.read(7, scene))
        p.make()
        assertEquals(start, p.read(7, scene)!!.made)
        assertNull("another place", p.read(7, scene.copy(at = LatLon(25.77, -80.19))))
        assertNull("another look", p.read(7, scene.copy(style = "another style")))
    }

    @Test fun nothingIsMadeTwiceWithinMinutes() = runTest {
        val p = pictures()
        p.make()
        val before = web.pictures.size
        assertTrue(p.make())
        assertEquals(before, web.pictures.size)
        p.make(force = true)
        assertTrue("unless somebody asks for it", web.pictures.size > before)
        assertEquals("the land is still the same", 1, maps)
        p.make(scene.copy(style = "another style"))
        assertEquals(2, maps)
    }

    @Test fun aMapThatNeverComesHoldsNothingUp() = runTest {
        broken = true
        val p = pictures()
        assertTrue(p.make())
        assertNull(p.read(7)!!.map)
        assertEquals(7, p.read(7)!!.frames.size)
        broken = false
        advanceTimeBy(1_800_000)
        p.make()
        assertNotNull("the next time it is there", p.read(7)!!.map)
    }

    @Test fun aWidgetThatIsGoneLeavesNothing() = runTest {
        val p = pictures()
        p.make()
        p.forget(7)
        assertNull(p.read(7))
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
    }

    /** Android refuses a widget whose pictures take more memory than one and a half screens. */
    @Test fun staysBelowWhatAWidgetMayHold() {
        for ((w, h) in listOf(300 to 200, 420 to 420, 900 to 600, 1200 to 900)) for (limit in listOf(6_900_000L, 12_000_000L)) for (frames in listOf(1, 7)) {
            val (map, radar) = scales(w, h, frames, 2.75f, limit)
            assertTrue("$w x $h, $frames in $limit", 4.0 * w * h * (map * map + frames * radar * radar) <= limit * 0.92)
            assertTrue(map <= 2.75f && radar <= 1f && map > 0.7f && radar > 0.3f)
        }
        assertEquals("a usual one is sharp", 2.75f to 1f, scales(380, 200, 7, 2.75f, 12_000_000))
    }
}
