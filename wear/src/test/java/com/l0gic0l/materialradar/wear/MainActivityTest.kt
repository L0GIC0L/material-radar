package com.l0gic0l.materialradar.wear

import android.content.Context
import android.content.Intent
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.wear.ui.Opening
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = LARGE)
class MainActivityTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun whatATileOpensItFor() {
        fun opened(intent: Intent) = MainActivity.openingOf(intent)
        assertEquals(Opening(radar = true, place = "4560349"), opened(MainActivity.intent(context, radar = true, place = "4560349")))
        assertEquals(Opening(radar = false, place = null), opened(MainActivity.intent(context)))
        assertNull("from the list of apps it goes where the settings say", opened(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)))
        assertNull(MainActivity.openingOf(null))
    }

    @Test fun aNewWatchLoadsLessRadarThanAPhone() {
        val state = WatchApp.of(context).weather.state.value
        assertEquals(emptyList<Any>(), state.pages)
        assertEquals(LoopStep.COARSE, state.prefs.radar.step)
        assertEquals(LookAhead.SHORT, state.prefs.radar.ahead)
        assertEquals(60, state.prefs.refreshMinutes)
    }
}
