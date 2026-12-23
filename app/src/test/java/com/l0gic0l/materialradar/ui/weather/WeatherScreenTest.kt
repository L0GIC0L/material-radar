package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.CardId
import com.l0gic0l.materialradar.data.HourMetric
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.StandInMap
import com.l0gic0l.materialradar.ui.StormWeb
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.modelOf
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.ui.until
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class WeatherScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val opened = mutableListOf<Place>()
    private var sky: Boolean? = null

    private val map = StandInMap()

    private fun show(prefs: UiPrefs = UiPrefs(theme = ThemeMode.DARK, dynamicColor = false), fold: Fold = Fold(), beside: Boolean = false, at: Instant = Fixtures.recorded, places: List<Place> = listOf(home, far), web: StormWeb = StormWeb { at.epochSecond }): AppModel {
        val app = modelOf(folder.newFolder(), prefs, web, places, at)
        compose.setContent {
            val light = prefs.theme == ThemeMode.LIGHT
            Stage(app.weather.state.collectAsState().value.prefs, fold, if (light) StandInMap(androidx.compose.ui.graphics.Color(0xFFE9EDF2), androidx.compose.ui.graphics.Color(0xFFCBD3DC)) else map) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { WeatherScreen(app, true, beside, Modifier.fillMaxSize(), { sky = it }, { opened += it }, {}, {}) }
            }
        }
        return app
    }

    private fun AppModel.ready(place: Place = home) = compose.until { weather.reports.value[place.id]?.forecast != null && weather.status.value[place.id]?.loading == false }
    private fun shot(name: String) {
        compose.waitForIdle()
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onRoot().captureRoboImage("src/test/screenshots/weather_$name.png")
    }

    private val noon = Instant.parse("2026-12-23T17:30:00Z")

    @Test fun showsNowAndWhatComes() {
        val app = show()
        app.ready()
        shot("phone")
        compose.onAllNodesWithText("Pittsburgh", substring = true).onFirst().assertIsDisplayed()
        compose.onNodeWithText("Tornado Warning").assertExists()
        assertEquals("white letters on the sky", true, sky)
        compose.onAllNodesWithTag("cards").onFirst().performScrollToNode(hasText("Two weeks"))
        compose.waitForIdle()
        assertFalse("the page's own on the bar", sky!!)
        shot("scrolled")
    }

    @Test fun lightByDay() {
        val app = show(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false), at = noon)
        app.ready()
        shot("light")
    }

    @Config(qualifiers = "w411dp-h4900dp-xhdpi")
    @Test fun everyCard() {
        val app = show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false))
        app.ready()
        compose.until { compose.onAllNodesWithText("Average").fetchSemanticsNodes().isNotEmpty() }
        shot("long_dark")
    }

    @Config(qualifiers = "w411dp-h4900dp-xhdpi")
    @Test fun everyCardByDay() {
        val app = show(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, icons = IconStyle.THEME), at = noon)
        app.ready()
        compose.until { compose.onAllNodesWithText("Average").fetchSemanticsNodes().isNotEmpty() }
        shot("long_light")
    }

    @Test fun anHourAndADayTellMore() {
        val app = show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, hiddenCards = CardId.entries.toSet() - setOf(CardId.HOURLY, CardId.DAILY)))
        app.ready()
        shot("two")
        compose.onAllNodesWithTag("cards").onFirst().performScrollToNode(hasText("Hour by hour"))
        compose.onNodeWithText("Wind").performClick()
        compose.waitForIdle()
        assertEquals(HourMetric.WIND, app.weather.state.value.prefs.metric)
        compose.onNodeWithContentDescription("Tue 9 PM", substring = true).performClick().assertIsSelected()
        compose.onNodeWithText("humidity", substring = true).assertExists()
        shot("wind")
        compose.onAllNodesWithTag("cards").onFirst().performScrollToNode(hasText("Two weeks"))
        compose.onNodeWithContentDescription("Tomorrow:", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Sunrise").assertExists()
        shot("day")
    }

    @Test fun theDotsOfThePlacesKeepOutOfTheWayOfTheMoon() {
        show().ready()
        val dots = compose.onNodeWithContentDescription("Place 1 of 2", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the sun and the moon pass on the right, and the dots reach to ${dots.right} of 411", dots.right < 240.dp)
    }

    @Test fun theNextPlaceIsASwipeAway() {
        val app = show()
        app.ready()
        compose.onRoot().performTouchInput { swipeLeft(startX = right * 0.9f, endX = right * 0.1f, durationMillis = 200) }
        app.ready(far)
        compose.until { app.weather.state.value.selected == far.id }
        compose.onAllNodesWithText("Paris", substring = true).onFirst().assertIsDisplayed()
        shot("paris")
        // And another screen can choose one, too.
        app.weather.select(home.id)
        compose.waitForIdle()
        compose.onAllNodesWithText("Pittsburgh", substring = true).onFirst().assertIsDisplayed()
    }

    @Test fun theSmallRadarOpensTheLargeOne() {
        val app = show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, hiddenCards = CardId.entries.toSet() - CardId.RADAR), at = noon)
        app.ready()
        compose.until { compose.onAllNodesWithText("Radar, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("radar")
        compose.onNode(hasContentDescription("Radar, opens the map")).performClick()
        assertEquals(listOf(home), opened)
    }

    /** A name of its own, for the card remembers the maps it had before. */
    @Test fun theMapOfTheSmallRadarNamesThePlace() {
        val app = show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, hiddenCards = CardId.entries.toSet() - CardId.RADAR), places = listOf(home.copy(name = "Steel City")))
        app.ready()
        compose.waitForIdle()
        assertTrue(map.stills.any { """"label":"Steel City"""" in it })
    }

    @Test fun withoutANetwork() {
        val web = StormWeb { Fixtures.recorded.epochSecond }.apply { down += "http" }
        val app = show(web = web)
        compose.until { app.weather.status.value[home.id]?.problem != null }
        compose.onNodeWithText(Problem.BUSY.label).assertIsDisplayed()
        shot("offline")
        web.down.clear()
        compose.onNodeWithText("Try again").performClick()
        app.ready()
    }

    @Test fun theFirstStart() {
        show(places = emptyList(), at = noon)
        compose.onNodeWithText("Use my location").assertIsDisplayed()
        shot("welcome")
    }

    @Test fun theFirstStartAtNight() {
        show(places = emptyList(), at = noon.plusSeconds(11 * 3600))
        shot("welcome_night")
    }

    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    @Test fun sideways() {
        val app = show()
        app.ready()
        shot("sideways")
    }

    @Config(qualifiers = "w421dp-h701dp-xhdpi")
    @Test fun besideTheRadar() {
        val app = show(beside = true, at = noon, fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f)))
        app.ready()
        assertEquals("the sky is a card here", false, sky)
        assertTrue(compose.onAllNodesWithText("Radar, ", substring = true).fetchSemanticsNodes().isEmpty())
        shot("beside")
    }

    @Config(qualifiers = "w701dp-h841dp-xhdpi")
    @Test fun halfFolded() {
        val app = show(fold = Fold(tabletop = true, hinge = Rect(0f, 841f, 1402f, 841f)))
        app.ready()
        shot("tabletop")
    }

    @Config(qualifiers = "w700dp-h1000dp-xhdpi")
    @Test fun twoColumns() {
        val app = show(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false), at = noon)
        app.ready()
        shot("columns")
    }

    private fun width(name: String) = compose.onNodeWithContentDescription(name, substring = true).getBoundsInRoot().let { it.right - it.left }

    @Config(qualifiers = "w700dp-h1000dp-xhdpi")
    @Test fun aCardThatWouldStandAloneTakesBothColumns() {
        val app = show(web = StormWeb("[0,0,0.4,0.9,2.1,3.2,1.4,0.6,0.2,0,0,0,0.3,0.5,0,0]") { Fixtures.recorded.epochSecond })
        app.ready()
        shot("columns_rain")
        assertTrue("the rain, above the hours", width("Rain by the quarter of an hour") > 560.dp)
    }

    @Config(qualifiers = "w700dp-h1000dp-xhdpi")
    @Test fun aCardWithNothingToSayDoesNotCount() {
        // By noon the recorded quarters of an hour are over, so there is no rain card, and the days are alone above the hours.
        val app = show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, cards = listOf(CardId.RAIN, CardId.DAILY, CardId.HOURLY, CardId.RADAR)), at = noon)
        app.ready()
        assertTrue("the days, above the hours", width("Tomorrow:") > 560.dp)
    }

    @Test fun onlyAnOddCardIsMadeWide() {
        assertEquals(setOf(CardId.HOURLY, CardId.RAIN), wideCards(listOf(CardId.RAIN, CardId.HOURLY, CardId.DAILY, CardId.RADAR)))
        assertEquals(setOf(CardId.HOURLY), wideCards(listOf(CardId.RAIN, CardId.RADAR, CardId.HOURLY, CardId.DAILY)))
        assertEquals(setOf(CardId.HOURLY, CardId.DAILY), wideCards(listOf(CardId.RAIN, CardId.RADAR, CardId.DAILY, CardId.HOURLY)))
        assertEquals(setOf(CardId.HOURLY), wideCards(listOf(CardId.HOURLY, CardId.DAILY)))
        assertEquals(setOf(CardId.HOURLY), wideCards(listOf(CardId.RAIN, CardId.DAILY, CardId.RADAR)))
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.6f)
    @Test fun largeLetters() {
        val app = show()
        app.ready()
        shot("large")
    }
}
