package com.l0gic0l.materialradar.wear.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.l0gic0l.materialradar.core.SpeedUnit
import com.l0gic0l.materialradar.core.TempUnit
import com.l0gic0l.materialradar.data.AccentColor
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.SkyMotion
import com.l0gic0l.materialradar.wear.OnWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsPageTest : OnWatch() {
    private val prefs get() = app.weather.state.value.prefs
    private fun settings() { scroll("Settings"); tap("Settings") }

    @Test fun theTemperatureInCelsius() {
        start()
        settings()
        shot("settings")
        compose.onNodeWithText("Auto, °F").assertIsDisplayed()
        tap("Temperature")
        compose.onNodeWithText("Auto").assertIsSelected()
        shot("settings_choice")
        tap("°C")
        compose.onNodeWithText("°C").assertIsSelected()
        assertEquals(TempUnit.C, prefs.temp)
        back()
        compose.onNodeWithText("°C").assertIsDisplayed()
        back()
        scroll("8°")
        tapTemperatureBackToAuto()
    }

    private fun tapTemperatureBackToAuto() {
        settings()
        tap("Temperature")
        tap("Auto")
        assertNull("Auto stands for the units of the country", prefs.temp)
    }

    @Test fun everyChoiceIsKept() {
        start()
        settings()
        fun choose(what: String, value: String) { scroll(what); tap(what); scroll(value); tap(value); back() }
        choose("Wind", "kn")
        assertEquals(SpeedUnit.KNOTS, prefs.speed)
        choose("Accent color", "Green")
        assertEquals(AccentColor.GREEN, prefs.accent)
        shot("settings_look")
        choose("Weather symbols", "Line")
        assertEquals(IconStyle.LINE, prefs.icons)
        choose("Sky", "Calm")
        assertEquals(SkyMotion.CALM, prefs.sky)
        choose("Update every", "2 hours")
        assertEquals(120, prefs.refreshMinutes)
        shot("settings_updates")
    }

    @Test fun startingOnTheRadar() {
        start()
        settings()
        scroll("Start on the radar").performClick()
        compose.waitForIdle()
        assertEquals(true, prefs.startOnRadar)
        compose.onNodeWithText("Start on the radar").assertIsOn()
    }

    @Test fun whereTheWeatherComesFrom() {
        start()
        settings()
        scroll("About")
        tap("About")
        shot("about")
        scroll("Open-Meteo")
        scroll("OpenStreetMap")
        shot("about_sources")
    }
}
