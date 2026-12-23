package com.l0gic0l.materialradar

import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.ui.Opening
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShortcutsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private fun offered() = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }.associate { it.shortLabel.toString() to MainActivity.openingOf(it.intent) }

    @Test fun theIconOffersTheRadarTheSearchAndTheFirstPlaces() {
        Shortcuts.publish(context, listOf(home, away, far))
        assertEquals(mapOf("Radar" to Opening(radar = true), "Search" to Opening(search = true), "Pittsburgh" to Opening(place = home.id), "New York" to Opening(place = away.id)), offered())
        Shortcuts.publish(context, listOf(far))
        assertEquals(setOf("Radar", "Search", "Paris"), offered().keys)
    }

    @Test fun theLauncherOpensTheAppAsItWas() {
        assertNull(MainActivity.openingOf(Intent(Intent.ACTION_MAIN)))
        assertNull(MainActivity.openingOf(null))
    }
}
