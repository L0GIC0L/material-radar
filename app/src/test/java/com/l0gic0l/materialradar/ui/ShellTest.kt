package com.l0gic0l.materialradar.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.map.MapState
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.data.ThemeMode
import java.time.Instant
import org.junit.Assert.assertEquals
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
abstract class InShell {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    /** How often a map was set up: making a real one anew takes seconds and loses what it has loaded. */
    protected var maps = 0
    private inner class CountedMap(private val inner: MapHost = StandInMap()) : MapHost by inner {
        @Composable
        override fun Map(state: MapState, visible: Boolean, modifier: Modifier) {
            DisposableEffect(state) { maps++; onDispose {} }
            inner.Map(state, visible, modifier)
        }
    }

    protected lateinit var app: PhoneModel
    protected val opening = mutableStateOf<Opening?>(null)
    protected var fold by mutableStateOf(Fold())
    protected var size by mutableStateOf<DpSize?>(null)
    protected val still = UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, radar = RadarPrefs(autoPlay = false))

    protected var time: Instant = Fixtures.recorded
    protected lateinit var web: StormWeb

    protected fun start(prefs: UiPrefs = still, first: Opening? = null) {
        web = StormWeb { time.epochSecond }
        app = modelOf(folder.root, prefs, web) { time }
        opening.value = first
        compose.setContent { Box(size?.let { Modifier.requiredSize(it) } ?: Modifier, contentAlignment = Alignment.Center) { Shell(app, CountedMap().let { m -> androidx.compose.runtime.remember { m } }, opening, fold) } }
        ready()
    }

    /** The place that is chosen is loaded; the others are when they are swiped to, or listed. */
    protected fun ready() = compose.until { app.weather.state.value.current?.id.let { app.weather.reports.value[it]?.forecast != null && app.weather.status.value[it]?.loading == false } }
    protected fun radarReady() {
        // A map that became larger asks for more a moment later.
        compose.pass(500)
        compose.until { app.radar.engine.state.value.let { it.slots.isNotEmpty() && it.loaded.size == it.slots.size } }
    }
    protected fun boundsOf(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    /** Nothing written there may have to be guessed. */
    protected fun shot(name: String) {
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onRoot().captureRoboImage("src/test/screenshots/app_$name.png")
    }

    protected fun tab(name: String) = compose.onNode(hasText(name) and isSelectable())
    protected fun go(name: String) { tab(name).performClick(); compose.waitForIdle() }
    protected fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
}

class ShellTest : InShell() {
    @Test fun theBarOpensEveryPlace() {
        start()
        tab("Weather").assertIsSelected()
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
        shot("phone_weather")
        go("Radar")
        radarReady()
        tab("Radar").assertIsSelected()
        compose.onNodeWithContentDescription("Layers").assertIsDisplayed()
        shot("phone_radar")
        go("Places")
        compose.onNodeWithText("City or ZIP code").assertIsDisplayed()
        shot("phone_places")
        go("Settings")
        compose.onNodeWithText("Search settings").assertIsDisplayed()
        shot("phone_settings")
        go("Weather")
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsDisplayed()
        go("Radar")
        assertEquals("the map is made once", 1, maps)
    }

    @Test fun backClosesPanelsThenTheRadarThenPages() {
        start()
        go("Settings")
        go("Radar")
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Storm tracks").assertIsDisplayed()
        back()
        compose.onNodeWithText("Storm tracks").assertDoesNotExist()
        tab("Radar").assertIsSelected()
        back()
        tab("Settings").assertIsSelected()
        back()
        tab("Weather").assertIsSelected()
    }

    @Test fun aTabIsAsItWasLeftAndStartsOverWhenTouchedAgain() {
        start()
        go("Settings")
        compose.onNodeWithText("Units").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Air pressure").assertExists()
        go("Weather")
        go("Settings")
        compose.onNodeWithText("Air pressure").assertExists()
        go("Settings")
        compose.onNodeWithText("Air pressure").assertDoesNotExist()
        compose.onNodeWithText("Search settings").assertIsDisplayed()
    }

    @Test fun opensWhereAWidgetPoints() {
        start(first = Opening(radar = true, place = far.id))
        tab("Radar").assertIsSelected()
        assertEquals(far.at.lat, app.radar.map.eye.center.lat, 0.01)
        compose.runOnIdle { opening.value = Opening(place = away.id) }
        compose.waitForIdle()
        tab("Weather").assertIsSelected()
        assertEquals(away.id, app.weather.state.value.selected)
        compose.runOnIdle { opening.value = Opening(search = true) }
        compose.waitForIdle()
        tab("Places").assertIsSelected()
        compose.onNodeWithContentDescription("City or ZIP code").assertIsDisplayed()
        // A place that was removed in the meantime does no harm.
        compose.runOnIdle { opening.value = Opening(place = "gone") }
        compose.waitForIdle()
        assertEquals(away.id, app.weather.state.value.selected)
    }

    @Test fun startsOnTheRadarIfAskedTo() {
        start(still.copy(startOnRadar = true))
        tab("Radar").assertIsSelected()
        back()
        tab("Weather").assertIsSelected()
    }

    @Test fun whoeverComesBackLaterSeesTheWeatherOfThen() {
        start()
        fun forecasts() = web.asked.count { "v1/forecast" in it && "models=ecmwf_ifs025,gfs" !in it }
        assertEquals("only the place that is looked at", 1, forecasts())
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        time = time.plusSeconds(3600)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.until { app.weather.reports.value[home.id]!!.forecast!!.fetchedAt == time.epochSecond }
        assertEquals(2, forecasts())
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun messagesAreShown() {
        start()
        app.say("Something happened")
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithText("Something happened").fetchSemanticsNodes().size)
    }
}

/** The same on the inner screen of a foldable, and while it is folded. */
class UnfoldedTest : InShell() {
    @Config(qualifiers = "w900dp-h900dp-xhdpi")
    @Test fun foldingKeepsEverything() {
        size = DpSize(400.dp, 840.dp)
        start()
        go("Radar")
        radarReady()
        go("Settings")
        compose.onNodeWithText("Motion").performScrollTo().performClick()
        compose.waitForIdle()
        size = DpSize(852.dp, 840.dp)
        compose.waitForIdle()
        compose.onNodeWithText("Reduce motion").assertExists()
        compose.onNodeWithContentDescription("Layers").assertIsDisplayed()
        tab("Settings").assertIsSelected()
        shot("unfolded_settings")
        size = DpSize(400.dp, 840.dp)
        compose.waitForIdle()
        compose.onNodeWithText("Reduce motion").assertExists()
        assertEquals("the map lives through it", 1, maps)
    }

    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun unfoldedTheRadarStandsBesideThePage() {
        start()
        radarReady()
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Layers").assertIsDisplayed()
        shot("pair")
        go("Radar")
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsNotDisplayed()
        radarReady()
        shot("pair_radar")
        back()
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsDisplayed()
        go("Places")
        shot("pair_places")
        assertEquals(1, maps)
    }

    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun likeABookBothSidesOfTheHingeAreUsed() {
        fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f))
        start()
        radarReady()
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsDisplayed()
        assertTrue("the map keeps to its side of the hinge", boundsOf("Live, 3 min old").left >= 846)
        shot("book")
        go("Radar")
        compose.onNodeWithTag("hero", useUnmergedTree = true).assertIsNotDisplayed()
        // The panel is open beside the map without being asked for, clear of the hinge, and the timeline is there too.
        assertTrue(boundsOf("Storm tracks").right <= 836)
        assertTrue(boundsOf("Live, 3 min old").right <= 836)
        shot("book_radar")
        assertEquals(1, maps)
    }

    @Config(qualifiers = "w673dp-h841dp-xhdpi")
    @Test fun likeALaptopTheMapStandsAboveTheHinge() {
        fold = Fold(tabletop = true, hinge = Rect(0f, 841f, 1346f, 841f))
        start()
        shot("tabletop")
        go("Radar")
        radarReady()
        shot("tabletop_radar")
        assertTrue(boundsOf("Storm tracks").top >= 841)
        go("Settings")
        compose.onNodeWithText("Look").performScrollTo().performClick()
        compose.waitForIdle()
        shot("tabletop_look")
    }

    @Config(qualifiers = "w673dp-h841dp-xhdpi")
    @Test fun unfoldedAndNarrowThereIsARail() {
        start(still.copy(theme = ThemeMode.DARK))
        shot("rail")
        go("Radar")
        radarReady()
        shot("rail_radar")
        go("Places")
        shot("rail_places")
    }
}
