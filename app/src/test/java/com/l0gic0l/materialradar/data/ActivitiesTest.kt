package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.Fixtures.at
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitiesTest {
    private fun outlook(a: Activity, hour: Int = 8, change: Hour.(Int, Int) -> Hour = { _, _ -> this }) = Activities.today(Fixtures.forecast(change = change), at(hour)).firstOrNull { it.activity == a }

    @Test fun aMildDayIsGoodForRunning() = assertTrue(outlook(Activity.RUNNING)!!.score >= 90)

    @Test fun theBestHoursAreFound() {
        // Rain until two, then dry.
        val o = outlook(Activity.CYCLING) { h, d -> if (d == 0 && h < 14) copy(rain = 2.0, chance = 90, code = 63) else this }!!
        assertTrue(o.from >= at(14).epochSecond)
        assertTrue(o.score >= 80)
    }

    @Test fun aWashoutSaysWhy() {
        val o = outlook(Activity.RUNNING) { _, _ -> copy(rain = 4.0, chance = 95, code = 65) }!!
        assertTrue(o.score < 40)
        assertEquals("Rain", o.reason)
        assertEquals("Windy", outlook(Activity.CYCLING) { _, _ -> copy(wind = 15.0, gust = 22.0) }!!.reason)
        assertEquals("Cold", outlook(Activity.RUNNING) { _, _ -> copy(temp = -18.0, feels = -26.0) }!!.reason)
        assertEquals("Hot", outlook(Activity.RUNNING) { _, _ -> copy(temp = 38.0, feels = 42.0) }!!.reason)
    }

    @Test fun starsNeedDarknessAndAClearSky() {
        val clear = outlook(Activity.STARGAZING) { _, _ -> copy(cloud = 0) }!!
        assertTrue(clear.score >= 90)
        assertTrue(clear.from >= at(21).epochSecond)
        val cloudy = outlook(Activity.STARGAZING) { _, _ -> copy(cloud = 100) }!!
        assertEquals("Clouds", cloudy.reason)
        assertTrue(cloudy.score < 20)
    }

    /** In the evening nothing is left of the day for what needs daylight. */
    @Test fun overForToday() = assertNull(outlook(Activity.GARDEN, hour = 22))
}
