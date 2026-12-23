package com.l0gic0l.materialradar.wear.ui

import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.Status
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pass
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.wear.OnWatch
import com.l0gic0l.materialradar.wear.SMALL
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class WeatherPageTest : OnWatch() {
    private fun theWholeWeather() {
        for (text in listOf("Pittsburgh", "47°", "Clear")) compose.onNodeWithText(text).assertIsDisplayed()
        compose.onNodeWithContentDescription("High 59°").assertIsDisplayed()
        compose.onNodeWithContentDescription("Low 30°").assertIsDisplayed()
        assertInTheCircle("Pittsburgh", "47°", "Clear")
        val next = compose.onNodeWithText("Tornado Warning").getBoundsInRoot().top
        val high = compose.onRoot().getBoundsInRoot().bottom
        assertTrue("What comes next peeks in from below: $next of $high", next < high - 12.dp)
    }

    @Test fun thePlaceAndItsWeatherFillTheScreen() {
        start()
        shot("weather")
        theWholeWeather()
    }

    @Config(qualifiers = SMALL)
    @Test fun alsoOnASmallWatch() {
        start()
        shot("weather_small")
        theWholeWeather()
    }

    @Test fun byDay() {
        time = Instant.parse("2026-12-23T17:30:00Z")
        start()
        shot("weather_day")
        compose.onNodeWithText("Cloudy").assertIsDisplayed()
        compose.onNodeWithText("57°").assertIsDisplayed()
    }

    @Test fun everythingElseIsBelow() {
        start()
        scroll("Radar")
        compose.onNodeWithText("No rain in the next 4 hours").assertIsDisplayed()
        shot("weather_radar")
        scroll("Next hours")
        shot("weather_hours")
        scroll("Next days")
        shot("weather_days")
        scroll("Humidity")
        shot("weather_details")
        scroll("Settings")
        compose.onNodeWithText("Places").assertExists()
        compose.onNodeWithText("Updated just now", substring = true).assertExists()
        shot("weather_end")
    }

    @Test fun rainOnItsWayIsDrawn() {
        start(rain = "[0.0,0.0,0.2,0.6,1.2,2.4,1.8,0.9,0.4,0.2,0.0,0.0,0.0,0.0,0.0,0.0]")
        scroll("Heavy rain starts in about 25 min")
        scroll("Rain by the quarter of an hour")
        shot("weather_rain")
    }

    @Test fun aWarningOpensInFull() {
        start()
        tap("Tornado Warning")
        compose.onNodeWithText("Until 7:30 PM").assertIsDisplayed()
        shot("warning")
        scroll("Norman")
        back()
        compose.onNodeWithText("Tornado Warning").assertExists()
        compose.onNodeWithText("47°").assertExists()
    }

    @Test fun theNextPlaceIsASwipeAway() {
        start(places = listOf(home, far))
        compose.onRoot().performTouchInput { swipeLeft(startX = right * 0.85f, endX = right * 0.1f, durationMillis = 200) }
        compose.until { app.weather.state.value.selected == far.id && app.weather.reports.value[far.id]?.forecast != null }
        compose.onNodeWithText("Paris").assertIsDisplayed()
        shot("weather_paris")
        app.weather.select(home.id)
        compose.waitForIdle()
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
    }

    @Test fun theHoursOpen() {
        start()
        scroll("Next hours").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Hours").assertIsDisplayed()
        shot("hours")
        // Midnight has the name of the day that begins with it.
        scroll("Tomorrow")
        shot("hours_later")
        scroll("Wed 6 AM").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("humidity", substring = true).assertExists()
        shot("hours_open")
    }

    @Test fun theDaysOpen() {
        start()
        scroll("Next days").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("14 days").assertIsDisplayed()
        shot("days")
        compose.onNodeWithContentDescription("Tomorrow:", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Tomorrow").assertIsDisplayed()
        shot("day")
        scroll("Sunrise")
        shot("day_details")
        back()
        scroll("Mon, Jan 4")
        shot("days_end")
    }

    /** As at the end of a tunnel. */
    @Test fun aConnectionThatComesBackIsSoonNoticed() {
        start(places = listOf(home), down = listOf("offline"))
        compose.until { app.weather.status.value[home.id] == Status(problem = Problem.OFFLINE) }
        compose.pass(5_000)
        assertEquals(Status(problem = Problem.OFFLINE), app.weather.status.value[home.id])
        web.down.clear()
        val start = SystemClock.uptimeMillis()
        compose.until { app.weather.reports.value[home.id]?.forecast != null }
        val waited = SystemClock.uptimeMillis() - start
        assertTrue("after $waited ms", waited < 17_000)
        compose.onNodeWithText("47°").assertIsDisplayed()
    }

    /** One that has had enough for today is not helped by being asked four times a minute. */
    @Test fun aBusyServiceIsLeftAlone() {
        start(places = listOf(home), down = listOf("v1/forecast"))
        compose.until { app.weather.status.value[home.id] == Status(problem = Problem.BUSY) }
        compose.pass(50_000)
        assertEquals(1, web.asked.count { "v1/forecast" in it })
    }

    @Test fun withoutANetwork() {
        start(places = listOf(home), down = listOf("http"))
        compose.until { app.weather.status.value[home.id]?.problem != null }
        compose.onNodeWithText(Problem.BUSY.label).assertIsDisplayed()
        assertInTheCircle(Problem.BUSY.label)
        shot("offline")
        web.down.clear()
        tap("Try again")
        ready()
        compose.onNodeWithText("47°").assertIsDisplayed()
    }

    @Test fun theFirstStart() {
        start(places = emptyList())
        shot("welcome")
        tap("Use my location")
        compose.until { app.weather.reports.value[Place.HERE]?.forecast != null }
        assertNotNull(app.weather.state.value.here)
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
        compose.onNodeWithContentDescription("Your location").assertIsDisplayed()
        shot("weather_here")
    }

    @Test fun aTileOpensItsPlace() {
        start(first = Opening(place = far.id))
        compose.until { app.weather.reports.value[far.id]?.forecast != null }
        assertEquals(far.id, app.weather.state.value.selected)
        compose.onNodeWithText("Paris").assertIsDisplayed()
        // The app is open already when another tile is tapped.
        opening.value = Opening(radar = true, place = home.id)
        compose.waitForIdle()
        assertEquals(home.id, app.weather.state.value.selected)
        compose.onNodeWithContentDescription("Play").assertIsDisplayed()
        back()
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
    }

    @Config(qualifiers = SMALL)
    @Test fun theCardsOnASmallWatch() {
        start()
        scroll("Next hours")
        shot("small_hours")
        scroll("Next days")
        shot("small_days")
        scroll("Humidity")
        shot("small_details")
    }

    /** Least of all the units that most people here have. */
    private fun noFactEndsInDots(name: String) {
        start()
        for (fact in listOf("Humidity", "Air quality", "Pressure", "Sunrise")) {
            scroll(fact)
            assertEquals("around $fact", emptyList<String>(), compose.cutShort())
            if (fact == "Pressure") shot(name)
        }
        compose.onNodeWithText("30.01 inHg").assertExists()
    }

    @Test fun theFacts() = noFactEndsInDots("facts")

    @Config(qualifiers = SMALL)
    @Test fun theFactsOnASmallWatch() = noFactEndsInDots("small_facts")

    @Config(qualifiers = SMALL, fontScale = 1.24f)
    @Test fun theFactsInLargeLetters() = noFactEndsInDots("small_large_facts")

    /** The largest letters a watch can be set to. */
    @Config(qualifiers = "$SMALL", fontScale = 1.24f)
    @Test fun withLargeLetters() {
        start()
        assertInTheCircle("Pittsburgh", "47°", "Clear")
        // There is no room for these, and half a line is worse than none.
        compose.onNodeWithContentDescription("High 59°").assertIsNotDisplayed()
        shot("small_large_letters")
        scroll("Next hours")
        compose.onNodeWithText("10PM").assertExists()
        compose.onNodeWithText("11PM").assertDoesNotExist()
        shot("small_large_hours")
        scroll("Next days")
        shot("small_large_days")
    }
}
