package com.l0gic0l.materialradar.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.map.MapState
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.data.ThemeMode
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    /** Every size it was given. A real one shows its last frame stretched to a new size until it has drawn another. */
    protected val sizes = mutableListOf<IntSize>()

    /** How often it was put on the screen. A real one is a view that shows nothing then until it has drawn again. */
    protected var shown = 0
    private inner class CountedMap(private val inner: MapHost = StandInMap()) : MapHost by inner {
        @Composable
        override fun Map(state: MapState, visible: Boolean, modifier: Modifier) {
            DisposableEffect(state) { maps++; onDispose {} }
            inner.Map(state, visible, modifier.onSizeChanged { sizes += it })
            AndroidView({ object : View(it) { override fun onAttachedToWindow() { super.onAttachedToWindow(); shown++ } } }, Modifier.size(0.dp))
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

    /** Goes through the longest loop picture by picture. The digits do not roll here, or the test could not look at them. */
    protected fun everyMomentIsReadable(name: String) {
        start(still.copy(reduceMotion = true, radar = RadarPrefs(autoPlay = false, ahead = LookAhead.LONG)))
        go("Radar")
        radarReady()
        val slots = app.radar.engine.state.value.slots
        assertTrue("the longest words come last", slots.last().time - time.epochSecond > 16 * 3600)
        val cut = slots.indices.flatMap { app.radar.engine.seek(it); compose.waitForIdle(); compose.cutShort() }.distinct()
        assertEquals("cut short", emptyList<String>(), cut)
        shot("far_ahead_$name")
    }

    protected fun tab(name: String) = compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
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
        assertEquals("and stays on the screen", 1, shown)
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
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun halfAPhoneIsEnoughForEveryMoment() {
        fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f))
        everyMomentIsReadable("book")
    }

    @Config(qualifiers = "w344dp-h882dp-xhdpi")
    @Test fun aCoverScreenIsEnoughForEveryMoment() = everyMomentIsReadable("cover")

    @Config(qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.5f)
    @Test fun largeLettersFitForEveryMoment() = everyMomentIsReadable("large_letters")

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
        assertEquals("the map does not flicker", 1, shown)
    }

    /** The pane is a window on the map, which is as large behind it as it will be on its own page. */
    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun theMapKeepsItsSizeWhenItsPaneGrows() {
        start()
        radarReady()
        val loaded = app.radar.engine.state.value.loaded
        go("Radar")
        assertEquals("what is there fits the large map too", loaded, app.radar.engine.state.value.loaded)
        radarReady()
        go("Weather")
        radarReady()
        assertEquals("$sizes", 1, sizes.distinct().size)
        // What is in the middle of the map is in the middle of the pane.
        val center = app.radar.map.eye.center
        middleOfPane().let { compose.onRoot().performTouchInput { click(it) } }
        compose.until { app.radar.tapped != null }
        val off = app.radar.tapped!!.at.distanceTo(center)
        assertTrue("$off m beside the middle", off < 500)
    }

    /** What the pane does not show of the map lies behind the weather, and has to be out of reach there. */
    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun aFingerOnTheWeatherDoesNotReachTheMap() {
        start()
        radarReady()
        val pane = compose.onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot
        assertTrue("the map reaches under it", (sizes.last().width - pane.width) / 2 > 100)
        for (down in listOf(0.15f, 0.5f, 0.85f)) {
            compose.onRoot().performTouchInput { click(Offset(pane.left - 60, pane.height * down)) }
            compose.waitForIdle()
            assertNull(app.radar.tapped)
        }
    }

    /** What the pane does not show of the map is red here. */
    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun whatIsSharedIsWhatThePaneShows() {
        start()
        radarReady()
        val map = sizes.last()
        for (page in listOf("Weather", "Radar")) {
            go(page)
            val seen = compose.onNodeWithTag("pane").fetchSemanticsNode().size
            val left = (map.width - seen.width) / 2f
            compose.runOnIdle { app.radar.map.picture = { createBitmap(map.width, map.height).applyCanvas { drawColor(Color.RED); drawRect(left, 0f, left + seen.width, map.height.toFloat(), Paint().apply { color = Color.GREEN }) } } }
            compose.onNodeWithContentDescription("Share this picture").performClick()
            compose.until { shadowOf(compose.activity).nextStartedActivity != null }
            val sent = BitmapFactory.decodeFile(File(compose.activity.cacheDir, "shared/radar.png").path)
            assertEquals(page, seen.width, sent.width)
            assertTrue("a line of text below it", sent.height > map.height)
            for (x in listOf(0, sent.width - 1)) assertEquals("$page at $x", Color.GREEN, sent.getPixel(x, map.height / 2))
        }
    }

    /** The specks blow where the map shows the place, also where it is wider than its pane. */
    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun theWindLiesOnTheMap() {
        start(still.copy(radar = RadarPrefs(autoPlay = false, overlays = setOf(Overlay.WIND))))
        radarReady()
        for (page in listOf("Weather", "Radar")) {
            go(page)
            compose.until { compose.onAllNodesWithTag("wind").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(page, sizes.last(), compose.onNodeWithTag("wind").fetchSemanticsNode().size)
        }
    }

    /** Beside the weather the panel comes from below, on the radar's own page from the side. */
    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun aPointTouchedInThePaneStaysInSight() {
        start()
        radarReady()
        val middle = middleOfPane()
        compose.onRoot().performTouchInput { click(middle) }
        compose.until { app.radar.tapped?.loading == false }
        compose.waitForIdle()
        val panel = compose.onNodeWithContentDescription("Close").fetchSemanticsNode().boundsInRoot
        val off = FloatArray(2)
        app.radar.map.eye.toScreen(app.radar.tapped!!.at, 0f, 0f, off)
        val y = middle.y + off[1] * compose.density.density
        assertTrue("the point is at $y, the panel begins at ${panel.top}", y < panel.top)
        assertEquals("nothing is beside the panel", 0f, off[0], 2f)
    }

    /** Held like a book, the panel opens on the other side of the hinge and covers nothing. */
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun likeABookTheMapStaysWhereItWasTouched() {
        fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f))
        start()
        go("Radar")
        radarReady()
        val eye = app.radar.map.eye
        compose.onRoot().performTouchInput { click(Offset(1200f, 1000f)) }
        compose.until { app.radar.tapped?.loading == false }
        compose.waitForIdle()
        assertTrue(compose.onNodeWithText("Save place").fetchSemanticsNode().boundsInRoot.right <= 836)
        assertEquals(eye, app.radar.map.eye)
    }

    /** What lies on the map changes with the page, but the map itself has to stay on the screen. */
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun likeABookTheMapDoesNotFlicker() {
        fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f))
        start()
        radarReady()
        sizes.clear()
        for (page in listOf("Radar", "Weather", "Places", "Radar")) {
            go(page)
            assertEquals("on the way to $page", 1, shown)
        }
        assertEquals("another size", emptyList<IntSize>(), sizes)
    }

    private fun middleOfPane(): Offset {
        val pane = compose.onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot
        return pane.center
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
        go("Weather")
        go("Radar")
        assertEquals("the map does not flicker", 1, shown)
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
