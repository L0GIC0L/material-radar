package com.l0gic0l.materialradar.ui.radar

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.modelOf
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.ui.theme.ThemeMode
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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

    private fun open(prefs: UiPrefs = UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, radar = still), fold: Fold = Fold()) {
        app = modelOf(folder.root, prefs)
        compose.setContent {
            val state by app.weather.state.collectAsState()
            Stage(state.prefs, fold) { RadarPane(app, visible = true, Modifier.fillMaxSize(), onShare = {}) }
        }
        compose.until { app.radar.engine.state.value.let { it.slots.isNotEmpty() && it.loaded.size == it.slots.size } }
        compose.waitForIdle()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("src/test/screenshots/radar_$name.png")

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

    @Test fun offline() {
        app = modelOf(folder.root, UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, radar = still), web = com.l0gic0l.materialradar.ui.StormWeb { com.l0gic0l.materialradar.Fixtures.recorded.epochSecond }.also { it.down += "offline"; it.down += "http" })
        val prefs = app.weather.state.value.prefs
        compose.setContent { Stage(prefs) { RadarPane(app, true, Modifier.fillMaxSize()) } }
        compose.until { app.radar.engine.state.value.problem != null }
        compose.waitForIdle()
        shot("offline")
    }
}
