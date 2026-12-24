package com.l0gic0l.materialradar.wear

import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.ui.home
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WatchApp::class, qualifiers = LARGE)
class WatchAppTest {
    private val app get() = ApplicationProvider.getApplicationContext<WatchApp>()
    private fun asked() = shadowOf(app).broadcastIntents.count { it.action == "android.support.wearable.complications.ACTION_REQUEST_UPDATE_ALL" }

    /** What the watch faces are told, and that this works without any on the device. */
    @Test fun tellsTheSystemWhenThereIsSomethingNew() {
        app.tell()
        assertEquals("nothing has changed", 0, asked())
        app.weather.addPlace(home)
        app.tell()
        assertEquals("all four complications", 4, asked())
        app.tell()
        assertEquals("nothing has changed since", 4, asked())
    }
}
