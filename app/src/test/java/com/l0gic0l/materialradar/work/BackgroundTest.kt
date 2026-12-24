package com.l0gic0l.materialradar.work

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.MainActivity
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.FakeWeb
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.ui.GADGETBRIDGE
import com.l0gic0l.materialradar.ui.Opening
import com.l0gic0l.materialradar.ui.StandInLocator
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pretendApp
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackgroundTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val phone = context.getSystemService(NotificationManager::class.java)
    private val web = FakeWeb()
    private val locator = StandInLocator()
    private var time = Fixtures.recorded

    @Before fun allow() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun titles() = phone.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) }.toSet()

    /** The app as the phone wakes it, with what it left behind the last time. */
    private suspend fun TestScope.wake(prefs: UiPrefs? = null, places: List<Place> = listOf(home)): Pair<Weather, Boolean> {
        val store = Store(folder.root)
        val weather = Weather(web, store, backgroundScope, StandardTestDispatcher(testScheduler)) { time }
        places.forEach(weather::addPlace)
        if (prefs != null) weather.setPrefs { prefs }
        val gadgets = Gadgets(context, weather, StandardTestDispatcher(testScheduler)) { time }
        val well = Background(context, weather, locator, store, gadgets, StandardTestDispatcher(testScheduler)) { time.atZone(Fixtures.zone) }.update()
        weather.flush()
        return weather to well
    }

    private val extreme = UiPrefs(alertLevel = AlertLevel.EXTREME)

    @Test fun fetchesTheWeatherAndTellsWhatWasAskedFor() = runTest {
        val (weather, well) = wake(extreme)
        assertTrue(well)
        assertNotNull(weather.reports.value[home.id]?.forecast)
        assertEquals(setOf("Tornado Warning"), titles())
        val n = phone.activeNotifications.single().notification
        assertEquals("extreme", n.channelId)
        assertEquals("Pittsburgh, until 7:30 PM", n.extras.getString(Notification.EXTRA_TEXT))
        // A tap shows the place, the button its radar.
        assertEquals(Opening(place = home.id), MainActivity.openingOf(shadowOf(n.contentIntent).savedIntent))
        assertEquals(Opening(radar = true, place = home.id), MainActivity.openingOf(shadowOf(n.actions.single().actionIntent).savedIntent))
        assertEquals("Radar", n.actions.single().title)
    }

    @Test fun nothingIsToldTwice() = runTest {
        wake(extreme)
        phone.cancelAll()
        time += Duration.ofMinutes(5)
        wake()
        assertEquals(emptySet<String>(), titles())
    }

    @Test fun aWarningThatIsOverLeaves() = runTest {
        wake(UiPrefs(alertLevel = AlertLevel.SEVERE))
        assertTrue("Winter Storm Warning" in titles())
        time += Duration.ofHours(2)
        wake()
        // The tornado is gone by then, the snow is not.
        assertFalse("Tornado Warning" in titles())
        assertTrue("Winter Storm Warning" in titles())
    }

    /** What the phone did not let through has not been told. */
    @Test fun notificationsThatAreSwitchedOffAreNotLost() = runTest {
        shadowOf(phone).setNotificationsEnabled(false)
        wake(extreme)
        assertEquals(emptySet<String>(), titles())
        shadowOf(phone).setNotificationsEnabled(true)
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        wake()
        assertEquals(emptySet<String>(), titles())
        allow()
        wake()
        assertEquals(setOf("Tornado Warning"), titles())
    }

    @Test fun thePhoneIsLookedForOnlyWhenItIsFollowed() = runTest {
        val here = home.copy(id = Place.HERE)
        fun follow(on: Boolean, allowed: Boolean) = UiPrefs(followInBackground = on).also { locator.allowedInBackground = allowed; locator.asked = 0; Store(folder.root).save(AppState(it, here = here)) }
        follow(on = false, allowed = true); wake(places = emptyList())
        assertEquals(0, locator.asked)
        follow(on = true, allowed = false); wake(places = emptyList())
        assertEquals(0, locator.asked)
        follow(on = true, allowed = true); wake(places = emptyList())
        assertEquals(1, locator.asked)
    }

    @Test fun theWatchGetsTheNewWeather() = runTest {
        pretendApp(GADGETBRIDGE, "Gadgetbridge")
        fun sent() = shadowOf(context).broadcastIntents.filter { it.`package` == GADGETBRIDGE }
        wake()
        assertEquals("Nobody asked for it", 0, sent().size)
        time += Duration.ofMinutes(30)
        val (weather) = wake(UiPrefs(gadgets = setOf(GADGETBRIDGE)))
        // The weather that has just been loaded, not that of the time before.
        assertEquals(time.epochSecond, weather.reports.value[home.id]?.forecast?.fetchedAt)
        assertEquals("Pittsburgh", JSONObject(sent().single().getStringExtra("WeatherJson")!!).getString("location"))
    }

    @Test fun saysWhenItIsWorthAnotherTry() = runTest {
        web.down["v1/forecast"] = IOException()
        assertFalse(wake().second)
        web.down.clear()
        assertTrue(wake().second)
    }

    /** Looking for warnings often must not mean loading the whole forecast as often. */
    @Test fun theForecastIsLoadedAsOftenAsWasSet() = runTest {
        val prefs = extreme.copy(refreshMinutes = 60)
        wake(prefs)
        repeat(3) { time += Duration.ofMinutes(15); wake() }
        assertEquals(1, web.count("v1/forecast"))
        assertEquals(4, web.count("alerts/active"))
        time += Duration.ofMinutes(15)
        wake()
        assertEquals(2, web.count("v1/forecast"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScheduleTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun start() = WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())

    private fun planned(): WorkInfo? = WorkManager.getInstance(context).getWorkInfosForUniqueWork(Schedule.NAME).get().singleOrNull { !it.state.isFinished }

    @Test fun howOften() {
        val places = listOf(home, away)
        assertEquals(30, Schedule.every(AppState(places = places)))
        assertEquals("Nothing to look for", 0, Schedule.every(AppState()))
        assertEquals(0, Schedule.every(AppState(UiPrefs(refreshMinutes = 0), places)))
        // Notifications are worth something only if they come in time.
        for (p in listOf(UiPrefs(alertLevel = AlertLevel.EXTREME), UiPrefs(rainSoon = true), UiPrefs(briefing = true))) {
            assertEquals(15, Schedule.every(AppState(p.copy(refreshMinutes = 360), places)))
            assertEquals(15, Schedule.every(AppState(p.copy(refreshMinutes = 0), places)))
        }
        // An old radar picture is of no use on the home screen either.
        assertEquals(15, Schedule.every(AppState(UiPrefs(refreshMinutes = 0), places), radar = true))
        assertEquals(0, Schedule.every(AppState(), radar = true))
    }

    @Test fun thePhoneIsTold() {
        Schedule.set(context, 30, wifiOnly = false)
        assertEquals(NetworkType.CONNECTED, planned()!!.constraints.requiredNetworkType)
        assertEquals(Duration.ofMinutes(30).toMillis(), planned()!!.periodicityInfo!!.repeatIntervalMillis)
        val id = planned()!!.id
        // A change goes for the same work, so that it does not start over.
        Schedule.set(context, 360, wifiOnly = true)
        assertEquals(id, planned()!!.id)
        assertEquals(NetworkType.UNMETERED, planned()!!.constraints.requiredNetworkType)
        assertEquals(Duration.ofHours(6).toMillis(), planned()!!.periodicityInfo!!.repeatIntervalMillis)
        Schedule.set(context, 0, wifiOnly = false)
        assertEquals(null, planned())
    }
}
