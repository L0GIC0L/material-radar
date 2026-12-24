package com.l0gic0l.materialradar.ui.settings

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.Corners
import com.l0gic0l.materialradar.data.LookPreset
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.PhoneModel
import com.l0gic0l.materialradar.ui.GADGETBRIDGE
import com.l0gic0l.materialradar.ui.Stage
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.modelOf
import com.l0gic0l.materialradar.ui.pretendApp
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.widget.RadarWidgetReceiver
import com.l0gic0l.materialradar.widget.WeatherWidgetReceiver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private lateinit var app: PhoneModel
    private val prefs get() = app.weather.state.value.prefs

    /** What Android's dialogs and file pickers answer, as there are none here. */
    private var allow = true
    private val file = Uri.parse("content://files/backup.json")
    private val android = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                @Suppress("UNCHECKED_CAST")
                val answer: Any = if (contract is ActivityResultContracts.RequestMultiplePermissions) (input as Array<String>).associateWith { allow } else file
                compose.runOnIdle { dispatchResult(requestCode, answer) }
            }
        }
    }

    private fun show(start: UiPrefs = UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false), first: String? = null, onOpen: (String) -> Unit = {}) {
        app = modelOf(folder.root, start)
        compose.setContent {
            val state by app.weather.state.collectAsState()
            val messages = remember { SnackbarHostState() }
            var open by remember { mutableStateOf(first) }
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides android) {
                Stage(state.prefs) {
                    Box {
                        val id = open
                        if (id == null) SettingsScreen(app, visible = true, messages) { open = it; onOpen(it) } else key(id) { SettingsPageScreen(app, id, messages) { open = null } }
                        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pages(p: UiPrefs = UiPrefs()) = settingsPages(p, SettingsActions(), Fixtures.us, "1.0.0")
    private fun tap(text: String) { compose.onNodeWithText(text).performScrollTo().performClick(); compose.waitForIdle() }
    /** A message lies over the lowest rows until it goes. */
    private fun messageGone() { compose.mainClock.advanceTimeBy(12_000); compose.waitForIdle() }
    /** Nothing written there may have to be guessed. */
    private fun shot(name: String) {
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onRoot().captureRoboImage("src/test/screenshots/settings_$name.png")
    }

    @Test fun everyPageOpensFromTheList() {
        var opened: String? = null
        show { opened = it }
        for (p in pages()) {
            tap(p.title)
            assertEquals(p.id, opened)
            val first = p.groups.first().rows.first().title.removeSuffix(" 1.0.0")
            assertTrue("${p.id} without $first", compose.onAllNodesWithText(first, substring = true).fetchSemanticsNodes().isNotEmpty())
            compose.mainClock.advanceTimeBy(1500)
            shot(p.id)
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
        }
    }

    @Test fun everySettingIsFoundByItsTitle() {
        for (p in pages()) for (row in p.groups.flatMap { it.rows }) {
            assertTrue(row.title, findSettings(pages(), row.title).any { (_, rows) -> rows.any { it.title == row.title } })
        }
        assertEquals(listOf("Look"), findSettings(pages(), "accent colour").map { it.first.title })
        assertEquals("Radar colors", findSettings(pages(), "radar palette").single().second.single().title)
        assertTrue(findSettings(pages(), "no such thing").isEmpty())
        assertTrue(findSettings(pages(), " ").isEmpty())
    }

    @Test fun titlesAreUnique() {
        // The same title twice would leave a search with two rows nobody can tell apart.
        for (p in pages()) assertEquals(p.id, p.groups.flatMap { it.rows }.map { it.title }.let { t -> t.filter { a -> t.count { it == a } > 1 } }, emptyList<String>())
    }

    @Test fun aSettingCanBeChangedInTheSearch() {
        show()
        tap("Search settings")
        compose.onNodeWithContentDescription("Search settings").performTextInput("corners")
        tap("Sharp")
        assertEquals(Corners.SHARP, prefs.corners)
        shot("search")
    }

    @Test fun aLookChangesTheLookAndNothingElse() {
        show(UiPrefs(dynamicColor = false, days = 7, alertLevel = AlertLevel.EXTREME, startOnRadar = true), "look")
        tap("Meadow")
        assertEquals(LookPreset.MEADOW.applyTo(prefs), prefs)
        assertEquals(7, prefs.days)
        assertEquals(AlertLevel.EXTREME, prefs.alertLevel)
        assertTrue(prefs.startOnRadar)
    }

    @Test fun resetAsksFirstAndKeepsThePlaces() {
        show(UiPrefs(corners = Corners.SHARP), "data")
        tap("Reset settings")
        assertEquals(Corners.SHARP, prefs.corners)
        compose.onNodeWithText("Reset").performClick()
        compose.waitForIdle()
        assertEquals(UiPrefs(), prefs)
        assertEquals(3, app.weather.state.value.places.size)
    }

    @Test fun whatRingsAsksAndroidFirst() {
        show(first = "updates")
        allow = false
        tap("Rain soon")
        assertFalse("switched on though it cannot ring", prefs.rainSoon)
        compose.onNodeWithText("The app may not send notifications").assertIsDisplayed()
        messageGone()
        allow = true
        tap("Rain soon")
        assertTrue(prefs.rainSoon)
        // Switching off needs no one's leave.
        allow = false
        tap("Rain soon")
        assertFalse(prefs.rainSoon)
    }

    @Test fun aSampleShowsWhatANotificationLooksLike() {
        val phone = ApplicationProvider.getApplicationContext<Application>().getSystemService(NotificationManager::class.java)
        show(first = "updates")
        allow = false
        tap("Send a sample")
        assertEquals(0, phone.activeNotifications.size)
        messageGone()
        allow = true
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        tap("Send a sample")
        assertEquals("nothing is known yet", 0, phone.activeNotifications.size)
        app.refresh()
        compose.until { app.weather.reports.value[home.id]?.forecast != null }
        tap("Send a sample")
        // Recorded in the evening, when the briefing is about the next day.
        assertEquals("Pittsburgh tomorrow: 60° / 39°", phone.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TITLE))
    }

    @Test fun widgetsArePutOnTheHomeScreen() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val home = AppWidgetManager.getInstance(context)
        fun count(of: Class<*>) = home.getAppWidgetIds(ComponentName(context, of)).size
        show(first = "updates")
        tap("Radar widget")
        compose.onNodeWithText("Hold an empty spot on your home screen and pick “Widgets”").assertIsDisplayed()
        messageGone()
        shadowOf(home).setRequestPinAppWidgetSupported(true)
        tap("Radar widget")
        assertEquals(0 to 1, count(WeatherWidgetReceiver::class.java) to count(RadarWidgetReceiver::class.java))
        tap("Forecast widget")
        assertEquals(1 to 1, count(WeatherWidgetReceiver::class.java) to count(RadarWidgetReceiver::class.java))
    }

    @Test fun withoutGadgetbridgeThereIsNothingToSwitchOn() {
        show(first = "updates")
        compose.onNodeWithText("Gadgetbridge").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Send to Gadgetbridge").assertDoesNotExist()
        compose.onNodeWithText("Send now").assertDoesNotExist()
        shot("watch_none")
    }

    @Test fun showsTheWayToTheAppForWatches() {
        show(first = "updates")
        tap("Material Radar for Wear OS")
        val opened = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals("https://github.com/L0GIC0L/material-radar/releases/latest", opened?.dataString)
    }

    @Test fun theWeatherGoesToTheWatchOnceItIsSwitchedOn() {
        fun sent() = shadowOf(ApplicationProvider.getApplicationContext<Application>()).broadcastIntents.map { it.`package` }
        pretendApp(GADGETBRIDGE, "Gadgetbridge")
        pretendApp("com.espruino.gadgetbridge.banglejs", "Bangle.js Gadgetbridge")
        show(first = "updates")
        compose.onNodeWithText("Send now").assertDoesNotExist()
        tap("Send to Gadgetbridge")
        assertEquals("Only to the one that was switched on", setOf(GADGETBRIDGE), prefs.gadgets)
        tap("Send now")
        assertEquals("nothing is known yet", emptyList<String?>(), sent())
        compose.onNodeWithText("There is no weather to send yet").assertIsDisplayed()
        messageGone()
        app.refresh()
        compose.until { app.weather.reports.value[home.id]?.forecast != null }
        tap("Send now")
        compose.onNodeWithText("Sent to Gadgetbridge").assertIsDisplayed()
        assertEquals(listOf<String?>(GADGETBRIDGE), sent())
        messageGone()
        compose.onNodeWithText("Send now").performScrollTo()
        shot("watch")
        tap("Send to Gadgetbridge")
        assertEquals(emptySet<String>(), prefs.gadgets)
        compose.onNodeWithText("Send now").assertDoesNotExist()
    }

    @Test fun theBriefingTimeIsPickedFromAClock() {
        show(UiPrefs(briefing = true, briefingAt = 7 * 60), "updates")
        tap("Briefing at")
        compose.onNodeWithContentDescription("8 o'clock").performClick()
        compose.waitForIdle()
        shot("time")
        compose.onNodeWithText("Set").performClick()
        compose.waitForIdle()
        assertEquals(8 * 60, prefs.briefingAt)
        compose.onNodeWithText("8:00 AM").assertExists()
    }

    @Test fun aBackupGoesToAFileAndComesBack() {
        val out = ByteArrayOutputStream()
        val files = shadowOf(ApplicationProvider.getApplicationContext<Application>().contentResolver)
        files.registerOutputStream(file, out)
        show(UiPrefs(corners = Corners.EXTRA, dynamicColor = false), "data")
        tap("Back up")
        compose.waitUntil(5000) { out.size() > 0 }
        compose.onNodeWithText("Backup saved").assertIsDisplayed()

        app.weather.removePlace(app.weather.state.value.places.first().id)
        app.prefs { copy(corners = Corners.SHARP) }
        files.registerInputStream(file, ByteArrayInputStream(out.toByteArray()))
        tap("Restore")
        compose.waitUntil(5000) { prefs.corners == Corners.EXTRA }
        assertEquals(3, app.weather.state.value.places.size)

        files.registerInputStream(file, ByteArrayInputStream("{\"app\":\"another\"}".toByteArray()))
        tap("Restore")
        compose.waitUntil(5000) { compose.onAllNodesWithText("That is not a Material Radar backup").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(Corners.EXTRA, prefs.corners)
    }

    @Test fun theStationsCanBeLeftOut() {
        show(first = "radar")
        assertTrue(prefs.radar.sharp)
        tap("Sharper up close")
        assertFalse(prefs.radar.sharp)
        tap("Sharper up close")
        assertTrue(prefs.radar.sharp)
    }

    @Test fun thePreviewFollowsTheUnits() {
        show(first = "units")
        compose.onNodeWithText("71 °F").assertIsDisplayed()
        tap("°C")
        compose.onNodeWithText("22 °C").assertIsDisplayed()
    }

    @Test fun pagesInTheDark() {
        show(UiPrefs(theme = ThemeMode.DARK, dynamicColor = false), "motion")
        compose.mainClock.advanceTimeBy(1500)
        shot("motion_dark")
    }
}
