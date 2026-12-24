package com.l0gic0l.materialradar.ui.places

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.StormWeb
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.modelOf
import com.l0gic0l.materialradar.ui.pass
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.ui.until
import org.junit.Assert.assertEquals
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
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class PlacesScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val web = StormWeb { Fixtures.recorded.epochSecond }
    private lateinit var app: AppModel
    private var opened: Place? = null
    private val places get() = app.weather.state.value.places

    private fun show(places: List<Place> = listOf(home, away, far), search: Boolean = false, prefs: UiPrefs = UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false)) {
        app = modelOf(folder.root, prefs, web, places)
        compose.setContent {
            val state by app.weather.state.collectAsState()
            val messages = remember { SnackbarHostState() }
            var searching by remember { mutableStateOf(search) }
            Stage(state.prefs) {
                Box {
                    PlacesScreen(app, visible = true, searching, { searching = it }, messages, onOpen = { opened = it }, onLocate = {})
                    SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        if (places.isNotEmpty() && !search) compose.until { app.weather.reports.value.size == places.size }
        compose.waitForIdle()
    }

    /** Nothing written there may have to be guessed. */
    private fun shot(name: String) {
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onRoot().captureRoboImage("src/test/screenshots/places_$name.png")
    }

    private fun look(name: String) { compose.onNodeWithContentDescription("City or ZIP code").performTextInput(name) }
    private fun search() = "geocoding".let { g -> web.asked.count { g in it } }
    private fun move(name: String, how: String) = compose.runOnUiThread { compose.onNodeWithContentDescription("Move $name").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == how }.action() }

    @Test fun everyPlaceShowsItsWeatherAndOpens() {
        show()
        compose.onAllNodesWithText("47°").assertCountEquals(3)
        compose.onNodeWithText("Paris").performClick()
        assertEquals(far, opened)
    }

    @Test fun aPlaceIsFoundByName() {
        show()
        compose.onNodeWithText("City or ZIP code").performClick()
        compose.waitForIdle()
        look("Port")
        look("land")
        compose.until { compose.onAllNodesWithText("Maine, United States").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("one question for the whole word", 1, search())
        shot("search")
        compose.onNodeWithText("Maine, United States").performClick()
        assertEquals("Portland" to "America/New_York", opened!!.let { it.name to it.zone })
        compose.waitForIdle()
        compose.onNodeWithText("Edit").assertIsDisplayed()
    }

    @Test fun coordinatesAreAPlaceToo() {
        show(search = true)
        look("40.44, -80.0")
        compose.until { compose.onAllNodesWithText("Pittsburgh").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, search())
        compose.onNodeWithText("Pittsburgh").performClick()
        assertEquals(40.44, opened!!.at.lat, 1e-9)
    }

    @Test fun aFailedSearchCanBeTriedAgain() {
        show(search = true)
        web.down += "geocoding"
        look("Portland")
        compose.until { compose.onAllNodesWithText("The service is busy", substring = true).fetchSemanticsNodes().isNotEmpty() }
        web.down.clear()
        compose.onNodeWithText("Try again").performClick()
        compose.until { compose.onAllNodesWithText("Maine, United States").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun placesAreRemovedAndPutBack() {
        show()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        shot("edit")
        compose.onNodeWithContentDescription("Remove New York").performClick()
        compose.pass(400)
        assertEquals(listOf(home, far), places)
        assertNull(app.weather.reports.value[away.id])
        compose.onNodeWithText("New York removed").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.until { app.weather.reports.value[away.id] != null }
        assertEquals("where it was", listOf(home, away, far), places)
        // The last of several is the one that can be taken back, right away.
        compose.onNodeWithContentDescription("Remove New York").performClick()
        compose.pass(400)
        compose.onNodeWithContentDescription("Remove Paris").performClick()
        compose.pass(400)
        compose.onNodeWithText("Paris removed").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()
        compose.pass(400)
        assertEquals(listOf(home, far), places)
    }

    /** Text fields in dialogs never come to rest in these tests; the ones on an emulator rename a place. */
    @Test fun placesArePutInOrder() {
        show()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        assertTrue(move("Paris", "Move up"))
        compose.waitForIdle()
        assertTrue(move("Pittsburgh", "Move down"))
        compose.waitForIdle()
        assertEquals(listOf(far, home, away), places)
        // By hand: down over the next row, and let go.
        compose.onNodeWithContentDescription("Move Paris").performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, 14f)) }; up() }
        compose.waitForIdle()
        assertEquals(listOf(home, far, away), places)
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paris").assertIsDisplayed()
    }

    @Test fun withoutPlacesThereIsNothingToEdit() {
        show(emptyList(), prefs = UiPrefs(theme = ThemeMode.DARK, dynamicColor = false))
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Use my location").assertIsDisplayed()
        shot("none")
    }

    @Test fun theLastPlaceCanGoToo() {
        show(listOf(home))
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Remove Pittsburgh").performClick()
        compose.pass(400)
        assertEquals(emptyList<Place>(), places)
        compose.onNodeWithText("Undo").performClick()
        compose.until { places == listOf(home) }
        assertEquals(home, app.weather.state.value.current)
    }
}
