package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.RadarColors
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TellingTest {
    private val us = Units.forLocale(Locale.US, false)
    private val metric = Units.forLocale(Locale.GERMANY, true)
    private fun say(kind: Kind?, value: Double, scale: Scale = if (kind == null) Scale.DBZ else Scale.TYPED, units: Units = us) = Telling.of(Reading(kind, value, scale), units)

    @Test fun rain() {
        assertEquals("Drizzle" to "12 dBZ", say(Kind.RAIN, 12.0))
        assertEquals("Light rain" to "25 dBZ, about 0.05 in/h", say(Kind.RAIN, 25.0))
        assertEquals("Heavy rain" to "45 dBZ, about 0.93 in/h", say(Kind.RAIN, 45.0))
        assertEquals("Heavy rain" to "45 dBZ, about 24 mm/h", say(Kind.RAIN, 45.0, units = metric))
        assertEquals("Torrential rain, maybe hail", say(Kind.RAIN, 58.0).first)
        assertTrue("hail does not make endless rain", Telling.rate(70.0) <= Telling.rate(53.0))
    }

    @Test fun snowAndIce() {
        assertEquals("Light snow", say(Kind.SNOW, 18.0).first)
        assertEquals("Heavy snow", say(Kind.SNOW, 37.0).first)
        assertEquals("an inch an hour is where heavy snow begins", "Snow" to "28 dBZ, about 1.1 in/h", say(Kind.SNOW, 28.0))
        assertEquals("Freezing rain", say(Kind.ICE, 28.0).first)
        assertEquals("Heavy sleet", say(Kind.SLEET, 45.0).first)
    }

    @Test fun otherScales() {
        assertEquals("Strong echo" to "45 dBZ; as rain, about 0.93 in/h", say(null, 45.0))
        assertEquals("Wind away from the radar" to "46 mph along the beam", say(null, 40.0, Scale.KNOTS))
        assertEquals("Wind toward the radar" to "74 km/h along the beam", say(null, -40.0, Scale.KNOTS, metric))
        assertEquals("Hardly any wind along the beam", say(null, 1.0, Scale.KNOTS).first)
        assertEquals("Storm top" to "32,000 ft", say(null, 32.0, Scale.KFT))
    }

    /** Where there is no picture of a point, nobody knows whether it is dry there. */
    @Test fun nothingToTell() {
        val slots = listOf(Slot(Moment(0, "x"), false), Slot(Moment(300, "x"), false))
        val some = LoopState(slots = slots, index = 1, newest = 1, loaded = setOf(0))
        assertEquals("before anything is known", "Loading", Telling.silence(LoopState()))
        assertEquals("Loading", Telling.silence(some.copy(loading = true)))
        assertEquals("it did not come", "No radar", Telling.silence(some))
        assertEquals("while it tries again", "No radar", Telling.silence(some.copy(problem = Problem.OFFLINE, loading = true)))
        assertEquals("the picture shows somewhere else", "Outside the map", Telling.silence(some.copy(index = 0)))
        assertEquals("the last pictures do, as there are no new ones", "No radar", Telling.silence(some.copy(index = 0, problem = Problem.OFFLINE)))
    }

    @Test fun legends() {
        val tones = Tones(0xFFD0BCFF.toInt(), 0xFFEFB8C8.toInt(), 0xFFF2B8B5.toInt(), dark = true)
        val typed = Legend.of(Scale.TYPED, RadarColors.VIVID, tones, us)
        assertEquals(listOf("Rain", "Snow", "Freezing rain", "Sleet"), typed.map { it.name })
        assertEquals(RadarPalette.color(RadarColors.VIVID, tones, Kind.RAIN, 65.0), typed[0].colors.last())
        val dbz = Legend.of(Scale.DBZ, RadarColors.CLASSIC, tones, us).single()
        assertEquals(listOf("10", "20", "30", "40", "50", "60", "70"), dbz.ticks.map { it.second })
        assertTrue(dbz.ticks.map { it.first }.zipWithNext().all { (a, b) -> a < b } && dbz.ticks.all { it.first in 0f..1f })
        val wind = Legend.of(Scale.KNOTS, RadarColors.VIVID, tones, us).single()
        assertEquals("toward", wind.ticks.first().second)
        assertEquals("away", wind.ticks.last().second)
        assertEquals(listOf("10", "20", "30", "40", "50", "60"), Legend.of(Scale.KFT, RadarColors.VIVID, tones, us).single().ticks.map { it.second })
    }

    @Test fun greatStorms() {
        assertTrue(GreatStorm.entries.size >= 10)
        for (s in GreatStorm.entries) {
            assertTrue(s.title, s.at in Mosaic.Region.CONUS)
            assertTrue("the archive begins at the end of 2010", s.from.toString() >= "2010-11-14")
        }
    }
}
