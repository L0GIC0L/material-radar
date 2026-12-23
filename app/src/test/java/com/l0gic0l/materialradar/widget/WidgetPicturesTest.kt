package com.l0gic0l.materialradar.widget

import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.radar.FakeRadar
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.ui.home
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app without anything that starts by itself, and with pictures of the test's own. */
internal class QuietApp : RadarApp() {
    override lateinit var radars: RadarPictures
    override fun onCreate() {}
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalGlanceApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = QuietApp::class)
class WidgetPicturesTest {
    @get:Rule val folder = TemporaryFolder()

    /**
     * A widget is drawn once for every size it may take: upright and lying, and on a foldable outside and inside.
     * Were each to read pictures of its own, they would be more than Android takes, and it would show nothing.
     */
    @Test fun allSizesOfAWidgetShowTheSamePictures() = runTest {
        val now = { 1797985200L + testScheduler.currentTime / 1000 }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val p = RadarPictures(folder.root, FakeRadar(now), { _, view, scale -> Bitmap.createBitmap((view.width * scale).toInt(), (view.height * scale).toInt(), Bitmap.Config.ARGB_8888) }, dispatcher, dispatcher, now)
        val scene = Scene(LatLon(40.44, -80.0), 6.7, 300, 200, loop = true, dark = true, style = "a style", radar = RadarPrefs(), tones = Tones(-1, -1, -1, dark = true))
        suspend fun make() = p.make(7, scene, density = 2f, limit = 12_000_000)
        make()
        val app = ApplicationProvider.getApplicationContext<QuietApp>()
        app.radars = p
        app.weather.update { copy(places = listOf(home)) }
        val seven = Class.forName("androidx.glance.appwidget.AppWidgetId").getConstructor(Int::class.java).newInstance(7) as GlanceId
        val drawn = mutableListOf<RemoteViews>()
        backgroundScope.launch { RadarWidget().runComposition(app, seven, sizes = listOf(DpSize(300.dp, 110.dp), DpSize(150.dp, 200.dp))).collect(drawn::add) }
        /** Part of the drawing happens on threads of its own, in real time. */
        suspend fun drawnSince(count: Int) = (1..200).any { advanceTimeBy(100); withContext(Dispatchers.Default) { delay(25) }; drawn.size > count }
        assertTrue("it is drawn", drawnSince(0))
        fun used() = RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(drawn.last()) as Int
        val one = p.read(7)!!.let { s -> s.map!!.allocationByteCount + s.frames.sumOf { it.picture.allocationByteCount } }
        assertEquals("as it is first drawn", one, used())
        val before = drawn.size
        advanceTimeBy(1_800_000)
        assertTrue(make())
        assertTrue("new pictures are shown", drawnSince(before))
        assertEquals("and with new pictures", one, used())
    }
}
