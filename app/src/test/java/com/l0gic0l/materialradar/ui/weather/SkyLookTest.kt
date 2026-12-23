package com.l0gic0l.materialradar.ui.weather

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.l0gic0l.materialradar.core.Sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyLookTest {
    private val leans = listOf(Color(0xFF1F4EB4), Color(0xFFB3261E), Color(0xFF7A5900), Color(0xFF006E1C), Color(0xFFFFD8E4))
    private fun look(sky: Sky, altitude: Double, cover: Int = 0, strength: Int = 2, lean: Color = leans[0]) = SkyLook.of(sky, strength, altitude, cover, lean)

    @Test fun whiteTextReadsOnEverySky() {
        for (sky in Sky.entries) for (altitude in -90..90 step 3) for (cover in listOf(0, 50, 100)) for (strength in 1..3) for (lean in leans) {
            val l = look(sky, altitude.toDouble(), cover, strength, lean)
            for (c in listOf(l.top, l.middle, l.low)) {
                val contrast = 1.05 / (c.luminance() + 0.05)
                assertTrue("$sky at $altitude°, $cover %: $contrast", contrast >= 4.5)
            }
        }
    }

    @Test fun nightIsDarkAndHasStars() {
        val day = look(Sky.CLEAR, 40.0)
        val night = look(Sky.CLEAR, -30.0)
        assertTrue(night.top.luminance() < day.top.luminance() / 4)
        assertEquals(0f, day.stars)
        assertEquals(1f, night.stars)
        assertEquals("not through a closed cover", 0f, look(Sky.RAIN, -30.0, 100).stars)
        assertTrue(look(Sky.PARTLY_CLOUDY, -30.0, 50).stars in 0.2f..0.8f)
    }

    @Test fun theHorizonGlowsAtSunset() {
        val dusk = look(Sky.CLEAR, 0.0).horizon
        assertTrue("warm", dusk.red > dusk.blue + 0.2f)
        val noon = look(Sky.CLEAR, 50.0).horizon
        assertTrue("blue", noon.blue > noon.red + 0.1f)
        val gray = look(Sky.CLOUDY, 0.0, 100).horizon
        assertTrue("clouds take the glow away", gray.red - gray.blue < 0.15f)
    }

    @Test fun badWeatherIsDarker() {
        fun light(sky: Sky, strength: Int = 2) = look(sky, 40.0, 100, strength).horizon.luminance()
        assertTrue(light(Sky.THUNDER) < light(Sky.RAIN))
        assertTrue(light(Sky.RAIN, 3) < light(Sky.RAIN, 1))
        assertTrue(light(Sky.RAIN) < light(Sky.CLOUDY))
        assertTrue(light(Sky.CLOUDY) < light(Sky.SNOW))
    }
}
