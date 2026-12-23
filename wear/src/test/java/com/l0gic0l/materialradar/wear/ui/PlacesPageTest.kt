package com.l0gic0l.materialradar.wear.ui

import android.app.Activity
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.wear.input.RemoteInputIntentHelper
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.wear.OnWatch
import com.l0gic0l.materialradar.wear.SMALL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class PlacesPageTest : OnWatch() {
    private val names get() = app.weather.state.value.pages.map { it.name }
    private fun places() { scroll("Places"); tap("Places") }

    /** Answers the watch's own page for typing and speaking. */
    private fun say(text: String) {
        val asked = checkNotNull(shadowOf(compose.activity).nextStartedActivityForResult) { "nothing was asked for" }
        assertTrue(RemoteInputIntentHelper.isActionRemoteInput(asked.intent))
        val inputs = RemoteInputIntentHelper.getRemoteInputsExtra(asked.intent)!!.toTypedArray()
        val answer = Intent().also { RemoteInput.addResultsToIntent(inputs, it, Bundle().apply { putCharSequence(inputs.single().resultKey, text) }) }
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(asked.intent, Activity.RESULT_OK, answer) }
        compose.waitForIdle()
    }

    @Test fun aPlaceIsAddedByVoiceOrKeyboard() {
        start(places = listOf(home))
        places()
        shot("places")
        scroll("Add a place")
        tap("Add a place")
        say("Portland")
        compose.until { compose.onAllNodes(hasText("Maine", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("search")
        compose.onNodeWithText("Maine", substring = true).performTouchInput { down(center); up() }
        compose.until { app.weather.state.value.current?.name == "Portland" }
        assertEquals(listOf("Pittsburgh", "Portland"), names)
        ready()
        compose.onNodeWithText("Portland").assertIsDisplayed()
        compose.onNodeWithText("47°").assertIsDisplayed()
    }

    @Config(qualifiers = SMALL)
    @Test fun aSmallWatchHasRoomForTheWholeName() {
        start(places = emptyList())
        tap("Use my location")
        compose.until { app.weather.reports.value[Place.HERE]?.forecast != null }
        places()
        compose.onNodeWithText("Pittsburgh").assertIsDisplayed()
        compose.onNodeWithContentDescription("Your location").assertIsDisplayed()
        shot("small_places")
    }

    @Test fun aPlaceIsChosen() {
        start()
        places()
        tap("New York")
        assertEquals(away.id, app.weather.state.value.selected)
        ready()
        compose.onNodeWithText("New York").assertIsDisplayed()
        compose.onNodeWithText("47°").assertIsDisplayed()
    }

    @Test fun holdingAPlaceMovesOrRemovesIt() {
        start()
        places()
        compose.onNodeWithText("New York").performTouchInput { longClick() }
        compose.waitForIdle()
        shot("place")
        tap("Move up")
        assertEquals(listOf("New York", "Pittsburgh", "Paris"), names)
        compose.onNodeWithText("Move up").assertDoesNotExist()
        tap("Remove")
        assertEquals(listOf("Pittsburgh", "Paris"), names)
        // It is gone, and so is its page.
        compose.onNodeWithText("Remove").assertDoesNotExist()
        compose.onNodeWithText("New York").assertDoesNotExist()
    }

    @Test fun thePlaceOneIsAt() {
        start(places = listOf(far))
        places()
        scroll("Use my location")
        tap("Use my location")
        compose.until { app.weather.state.value.current?.id == Place.HERE }
        compose.onNodeWithContentDescription("Your location").assertIsDisplayed()
        places()
        compose.onNodeWithText("Use my location").assertDoesNotExist()
        compose.onNodeWithText("Pittsburgh").performTouchInput { longClick() }
        compose.waitForIdle()
        tap("Remove")
        assertNull(app.weather.state.value.here)
        assertEquals(listOf("Paris"), names)
    }

    @Test fun nothingOfThatName() {
        start(places = listOf(home))
        web.down += "geocoding"
        places()
        scroll("Add a place")
        tap("Add a place")
        say("Nowhere")
        compose.until { compose.onAllNodes(hasText(Problem.BUSY.label)).fetchSemanticsNodes().isNotEmpty() }
        shot("search_failed")
        compose.onNodeWithText("Try again").assertExists()
    }
}
