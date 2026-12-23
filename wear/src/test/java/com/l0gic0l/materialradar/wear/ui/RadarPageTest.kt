package com.l0gic0l.materialradar.wear.ui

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
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pass
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.wear.OnWatch
import com.l0gic0l.materialradar.wear.SMALL
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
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
    private fun radar(place: String = home.id) {
        start(first = Opening(radar = true, place = place))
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

    @Test fun whenTheRadarCannotBeFetched() {
        start(first = Opening(radar = true, place = home.id), down = "http")
        compose.until { engine.problem != null }
        named("No radar").assertExists()
        shot("radar_failed")
    }
}
