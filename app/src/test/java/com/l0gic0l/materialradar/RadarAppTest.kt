package com.l0gic0l.materialradar

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.data.FakeWeb
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.ui.GADGETBRIDGE
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pretendApp
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The app as it starts on a phone, with recorded answers from the services. */
internal class RecordedApp : RadarApp() {
    override val web: Web = FakeWeb()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = RecordedApp::class)
class RadarAppTest {
    private val app get() = ApplicationProvider.getApplicationContext<RecordedApp>()
    private fun sent() = shadowOf(app).broadcastIntents.count { it.`package` == GADGETBRIDGE }

    /** Gives what is slowed down on purpose its time, and then what runs on other threads. */
    private fun settle(until: () -> Boolean = { false }) {
        val end = System.nanoTime() + (if (until()) 0 else 3_000_000_000L)
        do { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)); Thread.sleep(20) } while (!until() && System.nanoTime() < end)
    }

    @Test fun theWatchFollowsWhatTheOpenAppLearns() {
        pretendApp(GADGETBRIDGE, "Gadgetbridge")
        app.weather.addPlace(home)
        runBlocking { app.weather.refreshAll() }
        settle()
        assertEquals("Nobody asked for it", 0, sent())
        app.weather.setPrefs { copy(gadgets = setOf(GADGETBRIDGE)) }
        settle { sent() > 0 }
        assertEquals("As soon as it is switched on", 1, sent())
        // Changing something that has nothing to do with it does not send it again.
        app.weather.setPrefs { copy(days = 7) }
        settle()
        assertEquals(1, sent())
    }
}
