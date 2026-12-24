package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.Fixtures.at
import com.l0gic0l.materialradar.Fixtures.us
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    @Test fun againstYesterday() {
        fun words(yesterday: Double) = Words.versusYesterday(Fixtures.forecast { _, d -> if (d < 0) copy(temp = yesterday) else this }, at(12), us)
        assertEquals("9° warmer than yesterday at this time", words(15.0))
        assertEquals("18° colder than yesterday at this time", words(30.0))
        assertEquals("About the same as yesterday at this time", words(20.4))
    }

    @Test fun nothingToCompareWith() = assertNull(Words.versusYesterday(Fixtures.forecast(), at(12).minusSeconds(86400), us))

    private fun rain(vararg mm: Double, minute: Int = 0) = Words.rainAhead(Fixtures.forecast(steps = mm.toList()), at(12, minute), us)

    @Test fun rainThatIsComing() {
        assertEquals("Rain starts in about 45 min", rain(0.0, 0.0, 0.0, 0.5, 1.0, 0.0, 0.0, 0.0)!!.title)
        assertEquals("Rain is about to start", rain(0.0, 0.5, 0.5, 0.0, minute = 10)!!.title)
        assertEquals("Heavy rain starts in about 45 min", rain(0.0, 0.0, 0.0, 3.0, 4.0, 0.0)!!.title)
    }

    @Test fun rainThatIsHere() {
        assertEquals("Rain stops in about 30 min", rain(0.5, 0.4, 0.0, 0.0, 0.0, 0.0)!!.title)
        assertEquals("Rain for the next 2 hours or more", rain(0.5, 0.4, 0.4, 0.5, 0.3, 0.2, 0.3, 0.4)!!.title)
        // A gap of a quarter of an hour is not the end of the rain.
        assertEquals("Rain stops in about 1 h", rain(0.5, 0.0, 0.5, 0.5, 0.0, 0.0, 0.0)!!.title)
    }

    @Test fun dryOrUnknown() {
        assertEquals("No rain in the next 2 hours", rain(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)!!.title)
        assertTrue(rain(0.0, 0.0, 0.0, 0.0)!!.dry)
        // Too little to wet the ground.
        assertTrue(rain(0.0, 0.04, 0.0, 0.0)!!.dry)
        assertNull(rain())
        // The steps are from an old forecast and lie behind.
        assertNull(Words.rainAhead(Fixtures.forecast(steps = listOf(1.0, 1.0)), at(18), us))
    }

    @Test fun snowIsCalledSnow() {
        val f = Fixtures.forecast(steps = listOf(0.0, 0.0, 0.4, 0.4)).let { f -> f.copy(steps = f.steps.map { it.copy(snow = it.rain * 0.7) }) }
        assertEquals("Snow starts in about 30 min", Words.rainAhead(f, at(12), us)!!.title)
    }

    @Test fun aDayInWords() {
        val wet = Fixtures.forecast { h, d -> if (d == 0 && h in 15..18) copy(code = 63, rain = 2.0, chance = 80) else this }
        assertEquals("Mostly sunny with a high of 68°. Rain likely from 3 PM to 7 PM.", Words.day(wet, wet.days[1], us))
        val dry = Fixtures.forecast()
        assertEquals("Mostly sunny with a high of 68°.", Words.day(dry, dry.days[1], us))
        val allDay = Fixtures.forecast { _, d -> if (d == 0) copy(code = 61, rain = 1.0, chance = 90) else this }
        assertEquals("Light rain most of the day, with a high of 68°.", Words.day(allDay, allDay.days[1], us))
        val gale = Fixtures.forecast { h, d -> if (d == 0 && h == 14) copy(gust = 20.0) else this }
        assertEquals("Mostly sunny with a high of 68°. Gusts up to 45 mph.", Words.day(gale, gale.days[1], us))
    }

    /** Two showers are not a morning of rain. */
    @Test fun showersWithDryHoursBetweenThemComeOnAndOff() {
        fun day(vararg wet: Int) = Fixtures.forecast { h, d -> if (d == 0 && h in wet) copy(code = 80, rain = 1.0, chance = 70) else this }.let { Words.day(it, it.days[1], us) }
        assertEquals("Mostly sunny with a high of 68°. Rain likely on and off from 3 AM to 10 AM.", day(3, 9))
        assertEquals("one dry hour is only a pause", "Mostly sunny with a high of 68°. Rain likely from 7 AM to 10 AM.", day(7, 9))
        assertEquals("Mostly sunny with a high of 68°. Rain likely from 9 AM to 10 AM.", day(9))
    }

    @Test fun ages() {
        fun age(minutes: Long) = Words.age(at(12), at(12).plusSeconds(minutes * 60))
        assertEquals(listOf("Updated just now", "Updated 5 min ago", "Updated 1 h ago", "Updated 5 h ago", "Updated 2 days ago"), listOf(0L, 5L, 70L, 310L, 2900L).map(::age))
    }
}
