package com.l0gic0l.materialradar.wear.ui

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.children
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.map.MapState
import com.l0gic0l.materialradar.map.keepTouches
import com.l0gic0l.materialradar.ui.StandInMap
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pass
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.wear.OnWatch
import com.l0gic0l.materialradar.wear.SMALL
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
class RadarPageTest : OnWatch() {
    private val engine get() = app.radar.engine.state.value
    private val prefs get() = app.weather.state.value.prefs.radar
    private fun radar(place: String = home.id, map: MapHost = StandInMap()) {
        start(first = Opening(radar = true, place = place), map = map)
        loaded()
    }
    private fun loaded() {
        // A map that got its size asks for more a moment later.
        compose.pass(500)
        compose.until { engine.slots.isNotEmpty() && engine.loaded.size == engine.slots.size }
    }
    private fun named(name: String): SemanticsNodeInteraction = compose.onNodeWithContentDescription(name, substring = true)

    /** A point at the edge of the screen; 0 is on the right and 90 at the bottom. */
    private fun edge(degrees: Int, inside: Float): Offset {
        val r = compose.onRoot().fetchSemanticsNode().size.width / 2f
        val a = degrees * PI / 180
        return Offset(r + (r - inside) * cos(a).toFloat(), r + (r - inside) * sin(a).toFloat())
    }

    @Test fun theMapFillsTheScreen() {
        radar()
        shot("radar")
        for (name in listOf("Play", "Layers", "Back to Pittsburgh")) named(name).assertIsDisplayed()
        // What hangs along the upper edge says when the picture is from.
        named("7:1").assertExists()
        named("Live").assertExists()
        val map = app.radar.map.size!!
        assertEquals("round to the edge", compose.onRoot().getBoundsInRoot().let { it.right - it.left }, map.width)
        assertTrue("Pittsburgh is in the middle", app.radar.map.eye.center.distanceTo(home.at) < 1000)
    }

    @Config(qualifiers = SMALL)
    @Test fun alsoOnASmallWatch() {
        radar()
        shot("radar_small")
        named("Play").assertIsDisplayed()
    }

    @Test fun aTapPutsTheButtonsAwayAndBringsThemBack() {
        radar()
        fun touch() { compose.onRoot().performTouchInput { down(Offset(width * 0.5f, height * 0.4f)); up() }; compose.pass(1000) }
        touch()
        named("Play").assertDoesNotExist()
        shot("radar_bare")
        touch()
        named("Play").assertIsDisplayed()
        assertNull("nothing was asked about", app.radar.tapped)
    }

    @Test fun theCrownZooms() {
        radar()
        val before = app.radar.map.eye.zoom
        compose.onRoot().performRotaryScrollInput { repeat(5) { rotateToScrollVertically(40f) } }
        compose.waitForIdle()
        val closer = app.radar.map.eye.zoom
        assertTrue("$closer is closer than $before", closer > before + 0.3 && closer < before + 3)
        compose.onRoot().performRotaryScrollInput { repeat(5) { rotateToScrollVertically(-40f) } }
        compose.waitForIdle()
        assertEquals(before, app.radar.map.eye.zoom, 0.01)
    }

    /** Like the real one, this is a view that takes every touch it gets, and once it is there asks to be left alone with the first. */
    private class ViewMap(private val inner: MapHost = StandInMap()) : MapHost by inner {
        val touched = mutableListOf<Float>()

        @Composable override fun Map(state: MapState, visible: Boolean, modifier: Modifier) {
            inner.Map(state, visible, modifier)
            AndroidView({ context ->
                object : View(context) {
                    override fun onAttachedToWindow() { super.onAttachedToWindow(); post { parent.requestDisallowInterceptTouchEvent(true) } }
                    override fun onTouchEvent(event: MotionEvent): Boolean { touched += event.x; return true }
                }.apply { keepTouches() }
            }, modifier)
        }
    }

    private fun swipe(from: Float) {
        compose.onRoot().performTouchInput { swipe(Offset(from, height * 0.45f), Offset(width * 0.9f, height * 0.45f), 300) }
        compose.pass(1500)
    }

    @Test fun aSwipeFromTheLeftEdgeGoesBack() {
        val map = ViewMap()
        radar(map = map)
        swipe(from = 3f)
        assertEquals("nothing of it is for the map", emptyList<Float>(), map.touched)
        named("Radar pictures").assertDoesNotExist()
        compose.onNodeWithText("Feels like", substring = true).assertIsDisplayed()
    }

    /** Wear OS 6 waits for the swipe that goes back by itself, except where an app asks it not to. */
    @Test fun onlyTheTimelineIsKeptFromTheSystem() {
        radar()
        fun all(view: View): List<View> = listOf(view) + ((view as? ViewGroup)?.children?.flatMap(::all).orEmpty())
        val kept = compose.runOnIdle { all(compose.activity.window.decorView).flatMap { it.systemGestureExclusionRects } }
        val high = compose.onRoot().fetchSemanticsNode().size.height
        // Up to Wear OS 5 the library looks out for the swipe, and keeps the system from doing so all over the screen.
        val own = kept - Rect(0, 0, high, high)
        assertEquals("one is the library's: $kept", 1, own.size)
        assertTrue("the ring from end to end: $own", listOf(139, 90, 41).all { d -> edge(d, 14f).let { own.single().contains(it.x.roundToInt(), it.y.roundToInt()) } })
        assertTrue("not where a finger swipes back: $own", own.single().top > high * 0.6)
    }

    @Test fun anyOtherSwipeMovesTheMap() {
        val map = ViewMap()
        radar(map = map)
        repeat(2) {
            map.touched.clear()
            swipe(from = 100f)
            assertTrue("to the end of the swipe: ${map.touched}", map.touched.last() > 380)
            named("Radar pictures").assertIsDisplayed()
        }
    }

    @Test fun theLowerEdgeIsTheTimeline() {
        radar()
        val last = engine.slots.lastIndex
        assertTrue("an hour and what is to come: $last", last > engine.newest && engine.newest > 0)
        val at = { degrees: Int -> edge(degrees, 14f) }
        // Along the edge from the lower left, which is an hour ago, to the lower right.
        compose.onRoot().performTouchInput { down(at(139)); moveTo(at(135)) }
        compose.waitForIdle()
        assertTrue("near the start: ${engine.index}", engine.index <= 1)
        compose.onRoot().performTouchInput { for (d in 130 downTo 42 step 4) moveTo(at(d)) }
        compose.waitForIdle()
        assertEquals("the end", last, engine.index)
        named("Forecast, in").assertExists()
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        shot("radar_ahead")
        assertTrue("the map did not move along", app.radar.map.eye.center.distanceTo(home.at) < 1000)
        named("Play").assertIsDisplayed()
    }

    /** On the way from one picture to the next there is something to see as well. In the end it is a real one. */
    @Test fun betweenThePictures() {
        radar()
        val count = engine.slots.size
        fun at(place: Float) = edge(140 - ((place + 0.5f) * 100 / count).roundToInt(), 14f)
        compose.onRoot().performTouchInput { down(at(3f)); moveTo(at(6f)); moveTo(at(5.4f)) }
        compose.waitForIdle()
        assertEquals(5.4f, app.radar.engine.at.value, 0.2f)
        assertTrue(app.radar.engine.at.value % 1 != 0f)
        assertEquals(app.radar.engine.at.value.roundToInt(), engine.index)
        compose.onRoot().performTouchInput { up() }
        compose.pass(400)
        assertEquals(engine.index.toFloat(), app.radar.engine.at.value, 0f)
    }

    /** The ring may get shorter or longer while a finger rests on it. The loop does not get stuck between two pictures then. */
    @Test fun theRingChangesUnderTheFinger() {
        radar()
        val count = engine.slots.size
        fun at(place: Float) = edge(140 - ((place + 0.5f) * 100 / count).roundToInt(), 14f)
        compose.onRoot().performTouchInput { down(at(6f)); moveTo(at(9f)); moveTo(at(8.4f)) }
        compose.waitForIdle()
        assertTrue(app.radar.engine.at.value % 1 != 0f)
        app.radarPrefs { copy(length = LoopLength.SHORT) }
        compose.until { engine.slots.size.let { it != 0 && it != count } }
        compose.pass(400)
        assertEquals(engine.index.toFloat(), app.radar.engine.at.value, 0f)
    }

    @Test fun itPlays() {
        radar()
        val first = engine.index
        named("Play").performClick()
        compose.pass(400)
        assertTrue(engine.playing)
        compose.until { engine.index != first }
        named("Pause").performClick()
        compose.waitForIdle()
        assertEquals(false, engine.playing)
    }

    @Test fun whilePlayingTheButtonsStepAside() {
        radar()
        named("Play").performClick()
        compose.pass(7000)
        assertTrue(engine.playing)
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
        named("Radar pictures").assertExists()
    }

    @Test fun backToThePlace() {
        radar(away.id)
        assertTrue(app.radar.map.eye.center.distanceTo(away.at) < 1000)
        app.radar.map.go(home.at, 5.0)
        compose.waitForIdle()
        assertTrue(app.radar.map.eye.center.distanceTo(home.at) < 1000)
        named("Back to New York").performClick()
        compose.waitForIdle()
        assertTrue(app.radar.map.eye.center.distanceTo(away.at) < 1000)
    }

    @Test fun aLongTouchAsksWhatIsThere() {
        radar()
        compose.onRoot().performTouchInput { longClick(Offset(width * 0.4f, height * 0.4f)) }
        compose.until { app.radar.tapped?.loading == false }
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
        compose.onNodeWithText("47°").assertIsDisplayed()
        shot("radar_there")
        scroll("Add to places")
        tap("Add to places")
        assertEquals(4, app.weather.state.value.places.size)
        assertEquals("Pittsburgh", app.weather.state.value.current?.name)
        assertNull(app.radar.tapped)
    }

    @Test fun theLayersChangeTheMap() {
        radar()
        named("Layers").performClick()
        compose.waitForIdle()
        shot("layers")
        tap("Map")
        scroll("Satellite")
        tap("Satellite")
        compose.onNodeWithText("Satellite").assertIsSelected()
        back()
        assertEquals(MapStyle.SATELLITE, prefs.map)
        scroll("Past")
        tap("Past")
        tap("2 h")
        back()
        assertEquals(LoopLength.TWO, prefs.length)
        scroll("Storm tracks").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Storm tracks").assertIsOn()
        assertEquals(setOf(Overlay.WARNINGS, Overlay.CELLS), prefs.overlays)
        shot("layers_overlays")
        back()
        loaded()
        shot("radar_tracks")
    }

    @Test fun withoutAnyPlace() {
        time = Instant.parse("2026-12-23T17:30:00Z")
        start(places = emptyList(), first = Opening(radar = true))
        loaded()
        named("Play").assertIsDisplayed()
        named("Back to").assertDoesNotExist()
        shot("radar_nowhere")
    }

    /** What pictures there are is known from before, but none of them comes: that does not mean that it is dry. */
    @Test fun withoutAPictureItDoesNotSayThatItIsDry() {
        radar()
        web.down += "GetMap"
        app.radar.map.go(LatLon(35.0, -97.5), 6.0)
        compose.until { engine.problem != null }
        named("Live").assertDoesNotExist()
        named("No radar").assertExists()
        shot("radar_no_picture")
        compose.onRoot().performTouchInput { longClick(Offset(width * 0.4f, height * 0.4f)) }
        compose.until { app.radar.tapped?.loading == false }
        compose.onNodeWithText("Nothing on the radar").assertDoesNotExist()
        compose.onNodeWithText("No radar").assertIsDisplayed()
    }

    @Test fun whenTheRadarCannotBeFetched() {
        start(first = Opening(radar = true, place = home.id), down = listOf("http"))
        compose.until { engine.problem != null }
        named("No radar").assertExists()
        shot("radar_failed")
    }
}
