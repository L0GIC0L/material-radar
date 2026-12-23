package com.l0gic0l.materialradar.widget

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Reach
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class WidgetSetupTest {
    @get:Rule val compose = createComposeRule()

    private val state = AppState(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false), listOf(home, away))
    private val previewed = mutableListOf<WidgetSetup>()
    private var done: WidgetSetup? = null

    private fun show(radar: Boolean, start: WidgetSetup = WidgetSetup()) {
        compose.setContent {
            Stage(state.prefs) {
                WidgetSetupScreen(radar, state, start, { previewed += it; Box(Modifier.fillMaxWidth().height(200.dp).background(MaterialTheme.colorScheme.primaryContainer)) }, onBack = {}) { done = it }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(text: String) { compose.onNodeWithText(text).performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun aRadarWidgetCanShowAnotherPlaceFromFurtherAway() {
        show(radar = true)
        compose.onNode(isSelectable() and hasText("First in the list")).assertIsSelected()
        tap(away.name)
        tap("Wide")
        tap("Play the last hour")
        assertEquals("the preview follows", WidgetSetup(away.id, reach = Reach.WIDE, loop = false), previewed.last())
        compose.onRoot().captureRoboImage("src/test/screenshots/widget_setup.png")
        compose.onNodeWithText("Done").performClick()
        assertEquals(WidgetSetup(away.id, reach = Reach.WIDE, loop = false), done)
    }

    @Test fun aForecastWidgetCanBePlain() {
        show(radar = false, WidgetSetup(place = "taken off the list"))
        compose.onNode(isSelectable() and hasText("First in the list")).assertIsSelected()
        tap("Plain")
        compose.onNodeWithText("Done").performClick()
        assertEquals(true, done?.plain)
    }
}
