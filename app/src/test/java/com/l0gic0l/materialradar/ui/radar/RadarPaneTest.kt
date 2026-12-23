package com.l0gic0l.materialradar.ui.radar

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mark
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.radar.Shape
import com.l0gic0l.materialradar.radar.Tapped
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.StormWeb
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.modelOf
import com.l0gic0l.materialradar.ui.pass
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CompletableDeferred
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class RadarPaneTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private lateinit var app: AppModel
    private val still = RadarPrefs(autoPlay = false, length = LoopLength.HOUR)

    private val storm = StormWeb { Fixtures.recorded.epochSecond }

    /** As long as this is set, pictures wait for it and then fail. */
    private var broken: CompletableDeferred<Unit>? = null
    private val web = object : Web {
        override suspend fun bytes(url: String, maxAge: Int): ByteArray {
            broken?.takeIf { "GetMap" in url || ".png" in url }?.let { it.await(); throw WebError(503) }
            return storm.bytes(url, maxAge)
        }
    }

    private fun open(prefs: UiPrefs = UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, radar = still), fold: Fold = Fold()) {
        app = modelOf(folder.root, prefs, web = web)
        compose.setContent {
            val state by app.weather.state.collectAsState()
            Stage(state.prefs, fold) { RadarPane(app, visible = true, Modifier.fillMaxSize(), onShare = {}) }
        }
        loaded()
    }

    private fun loaded() {
        compose.until { app.radar.engine.state.value.let { it.slots.isNotEmpty() && !it.loading && it.loaded.size == it.slots.size } }
        compose.waitForIdle()
    }

    /** Nothing written there may have to be guessed. */
    private fun shot(name: String) {
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onRoot().captureRoboImage("src/test/screenshots/radar_$name.png")
    }

    @Test fun phone() {
        open()
        shot("phone")
        compose.onNodeWithText("Live, 3 min old").assertExists()
        compose.onNodeWithContentDescription("Later picture").performClick()
        compose.onNodeWithText("Forecast, in", substring = true).assertExists()
        compose.onNodeWithContentDescription("Play").performClick()
        assertTrue(app.radar.engine.state.value.playing)
        compose.onNodeWithContentDescription("Pause").performClick()
        assertFalse(app.radar.engine.state.value.playing)
    }

    /** A finger goes through the time between the pictures as well, but leaves a real one behind. */
    @Test fun aFingerOnTheTimeline() {
        open()
        val engine = app.radar.engine
        val timeline = compose.onNodeWithContentDescription("Time of the picture")
        val count = engine.state.value.slots.size
        timeline.performTouchInput { down(Offset(width * 3.5f / count, centerY)); moveTo(Offset(width * 5f / count, centerY)); moveTo(Offset(width * 6.3f / count, centerY)) }
        compose.waitForIdle()
        assertEquals(5.8f, engine.at.value, 0.02f)
        assertEquals("the nearest", 6, engine.state.value.index)
        shot("timeline_between")
        timeline.performTouchInput { up() }
        compose.pass(400)
        assertEquals(6f, engine.at.value, 0f)
        timeline.performTouchInput { click(Offset(width * 2.2f / count, centerY)) }
        compose.pass(400)
        assertEquals("a touch is enough", 2f, engine.at.value, 0f)
    }

    /** The timeline may get shorter or longer while a finger rests on it. The loop does not get stuck between two pictures then. */
    @Test fun theTimelineChangesUnderTheFinger() {
        open()
        val engine = app.radar.engine
        val timeline = compose.onNodeWithContentDescription("Time of the picture")
        val count = engine.state.value.slots.size
        timeline.performTouchInput { down(Offset(width * 6.5f / count, centerY)); moveTo(Offset(width * 8f / count, centerY)); moveTo(Offset(width * 9.3f / count, centerY)) }
        compose.waitForIdle()
        assertTrue(engine.at.value % 1 != 0f)
        app.radarPrefs { copy(length = LoopLength.SHORT) }
        compose.until { engine.state.value.slots.size.let { it != 0 && it != count } }
        compose.pass(400)
        assertEquals(engine.state.value.index.toFloat(), engine.at.value, 0f)
    }

    @Test fun phoneLight() {
        open(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, radar = still))
        shot("phone_light")
    }

    @Test fun layers() {
        open()
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.waitForIdle()
        shot("layers")
        compose.onNodeWithText("Storm tracks").performClick()
        assertTrue(Overlay.CELLS in app.weather.state.value.prefs.radar.overlays)
        compose.onNodeWithText("Radar").performClick()
        compose.waitForIdle()
        shot("layers_radar")
        compose.onNodeWithText("Sharper up close").performScrollTo().performClick()
        assertFalse(app.weather.state.value.prefs.radar.sharp)
        compose.onNodeWithText("Map").performScrollTo().performClick()
        compose.waitForIdle()
        shot("layers_map")
        compose.onNodeWithText("Loop").performClick()
        compose.waitForIdle()
        shot("layers_loop")
        compose.onNodeWithText("Smooth motion").performScrollTo().performClick()
        assertFalse(app.weather.state.value.prefs.radar.glide)
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Storm tracks").assertDoesNotExist()
    }

    @Test fun tapped() {
        open()
        compose.onRoot().performTouchInput { click(Offset(width * 0.55f, height * 0.42f)) }
        compose.until { app.radar.tapped?.loading == false }
        compose.waitForIdle()
        shot("tapped")
        assertNotNull(app.radar.tapped!!.forecast)
        compose.onNodeWithText("Save place").performScrollTo().performClick()
        assertEquals("it is one of them already", 4, app.weather.state.value.places.size)
        compose.onNodeWithContentDescription("Close").performClick()
        assertNull(app.radar.tapped)
    }

    /** The map has the watch with its number and the weather service sends it without. That is one and the same. */
    @Test fun theSameWatchIsToldOnce() {
        val alerts = Nws.parseAlerts(Fixtures.bytes("weather/alerts.json").decodeToString())
        val watch = alerts.first { it.event == "Tornado Warning" }.copy(event = "Tornado Watch", headline = "")
        val mark = Mark(Shape.AREA, emptyList(), 0, "Tornado Watch 731", "Until 10:00 PM")
        compose.setContent {
            Stage(UiPrefs(dynamicColor = false)) {
                Column { TapContent(Tapped(home.at, listOf(mark), null, alerts = listOf(watch)), null, true, emptyList(), LoopState(), Fixtures.recorded, false, { null }, {}, {}, {}) }
            }
        }
        compose.onAllNodesWithText("Tornado Watch", substring = true).assertCountEquals(1)
        compose.onNodeWithText("Tornado Watch 731").assertExists()
    }

    @Test fun stationsAndThePast() {
        open()
        compose.onNodeWithContentDescription("Radar stations").performClick()
        compose.waitForIdle()
        shot("stations")
        compose.onNodeWithText("Pittsburgh, PA").performClick()
        assertEquals(Mode.Site("KPBZ", false), app.radar.engine.state.value.mode)
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("KPBZ Pittsburgh, PA").assertExists()
        compose.onNodeWithContentDescription("Past storms").performClick()
        compose.waitForIdle()
        shot("past")
        compose.onNodeWithText("Moore tornado").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Moore tornado").assertExists()
        compose.onAllNodesWithText("May 20, 2013").assertCountEquals(2)
        compose.onNodeWithContentDescription("Back to now, all radars").performClick()
        assertEquals(Mode.Live, app.radar.engine.state.value.mode)
    }

    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    @Test fun phoneSideways() {
        open()
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.waitForIdle()
        shot("sideways")
    }

    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun unfolded() {
        open()
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.waitForIdle()
        shot("unfolded")
    }

    @Config(qualifiers = "w701dp-h841dp-xhdpi")
    @Test fun tabletop() {
        open(fold = Fold(tabletop = true, hinge = Rect(0f, 841f, 1402f, 841f)))
        shot("tabletop")
    }

    /** Only a picture of the place can tell what falls there, or that it is dry. */
    @Test fun nothingIsSaidOfWhatTheMapDoesNotShow() {
        open()
        compose.onNodeWithText("Drizzle").assertExists()
        app.radar.map.go(LatLon(35.0, -97.5), 7.0)
        compose.pass(2000)
        loaded()
        compose.onNodeWithText("Outside the map").assertExists()
        app.radar.map.go(home.at, 7.0)
        compose.pass(2000)
        loaded()
        compose.onNodeWithText("Drizzle").assertExists()
    }

    /** While the map moves on, the last pictures stand in for the next ones. When those do not come, they are gone, too. */
    @Test fun aPictureThatDidNotComeSaysNothing() {
        open()
        val failure = CompletableDeferred<Unit>().also { broken = it }
        app.radar.map.go(LatLon(40.0, -82.0), 5.5)
        compose.until { app.radar.engine.state.value.let { it.loading && it.loaded.isEmpty() } }
        compose.waitForIdle()
        compose.onNodeWithText("Drizzle").assertExists()
        failure.complete(Unit)
        compose.until { app.radar.engine.state.value.problem != null }
        compose.waitForIdle()
        shot("no_picture")
        compose.onNodeWithText("Drizzle").assertDoesNotExist()
        compose.onNodeWithText("Dry").assertDoesNotExist()
        compose.onNodeWithText("Live", substring = true).assertDoesNotExist()
        compose.onNodeWithText("It tries again by itself").assertExists()
        compose.onRoot().performTouchInput { click(Offset(width * 0.55f, height * 0.42f)) }
        compose.until { app.radar.tapped?.loading == false }
        compose.waitForIdle()
        shot("no_picture_tapped")
        compose.onNodeWithText("Nothing on the radar").assertDoesNotExist()
    }

    @Test fun offline() {
        storm.down += "offline"
        app = modelOf(folder.root, UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, radar = still), web = web)
        val prefs = app.weather.state.value.prefs
        compose.setContent { Stage(prefs) { RadarPane(app, true, Modifier.fillMaxSize()) } }
        compose.until { app.radar.engine.state.value.problem != null }
        compose.waitForIdle()
        shot("offline")
    }
}
