package com.l0gic0l.materialradar.ui.weather

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.HourMetric
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HourWordsTest {
    private val f = Fixtures.pittsburgh
    private val now = Fixtures.recorded
    private val us = Fixtures.us
    private val hour = f.hoursFrom(now).first()

    @Test fun sayWhatADayBrings() {
        val day = f.hoursFrom(now).take(24)
        assertEquals("From 39° to 58° in the next 24 hours", HourWords.summary(HourMetric.TEMPERATURE, day, us))
        assertEquals("Up to 94%, 0.06 in in the next 24 hours", HourWords.summary(HourMetric.RAIN, day, us))
        assertEquals("Up to 16 mph, gusts to 34 mph", HourWords.summary(HourMetric.WIND, day, us))
        assertEquals("From 52% to 86% in the next 24 hours", HourWords.summary(HourMetric.HUMIDITY, day, us))
        assertEquals("Falling from 30.01 to 29.69 inHg", HourWords.summary(HourMetric.PRESSURE, day, us))
        val dry = day.map { it.copy(rain = 0.0, chance = 4) }
        assertEquals("No rain expected in the next 24 hours", HourWords.summary(HourMetric.RAIN, dry, us))
        assertEquals("Snow counts too", "Up to 80%, 1.2 in of snow in the next 24 hours", HourWords.summary(HourMetric.RAIN, dry.mapIndexed { i, h -> if (i < 3) h.copy(rain = 1.0, snow = 1.0, chance = 80) else h }, us))
        assertEquals("Steady at 30.01 inHg", HourWords.summary(HourMetric.PRESSURE, day.map { it.copy(pressure = 1016.2) }, us))
        assertEquals("No sun to speak of", HourWords.summary(HourMetric.UV, day.map { it.copy(uv = 0.2) }, us))
        assertEquals("Peaks at 6, high", HourWords.summary(HourMetric.UV, day.map { it.copy(uv = 6.1) }, us))
        assertEquals("Mostly clear skies", HourWords.summary(HourMetric.CLOUD, day.map { it.copy(cloud = 20) }, us))
    }

    @Test fun tellAnHour() {
        assertEquals("Feels like 40°, wind 6 mph SE, humidity 58%", HourWords.hour(hour.copy(feels = 4.7, wind = 2.6, windFrom = 135, humidity = 58, chance = 3, rain = 0.0), us))
        assertEquals("Feels like 40°, 60% chance of rain, 0.04 in, wind 6 mph SE, humidity 58%", HourWords.hour(hour.copy(feels = 4.7, wind = 2.6, windFrom = 135, humidity = 58, chance = 60, rain = 1.0, snow = 0.0), us))
    }

    @Test fun whyItFeelsDifferent() {
        val n = f.now
        assertEquals("The wind makes it feel colder", Feel.reason(n.copy(temp = 2.0, feels = -3.0, wind = 8.0)))
        assertEquals("The damp air makes it feel warmer", Feel.reason(n.copy(temp = 30.0, feels = 35.0, dew = 24.0)))
        assertEquals("The sun makes it feel warmer", Feel.reason(n.copy(temp = 15.0, feels = 18.0, dew = 5.0, day = true)))
        assertEquals("The dry air makes it feel colder", Feel.reason(n.copy(temp = 24.0, feels = 21.0, wind = 1.0)))
        assertEquals("Close to the real temperature", Feel.reason(n.copy(temp = 10.0, feels = 10.8)))
    }

    @Test fun howTheAirIs() {
        assertEquals("Dry", Feel.air(2.0)); assertEquals("Comfortable", Feel.air(12.0)); assertEquals("Sticky", Feel.air(18.5)); assertEquals("Oppressive", Feel.air(24.0))
        assertEquals("Fog", Feel.sight(700.0)); assertEquals("Hazy", Feel.sight(6000.0)); assertEquals("Very clear", Feel.sight(33000.0))
    }

    @Test fun thePressureGoesSomewhere() {
        assertEquals(Trend.FALLING, Trend.of(f.copy(hours = f.hours.map { it.copy(pressure = 1010 - (it.time - now.epochSecond) / 3600.0 * 0.6) }), now))
        assertEquals(Trend.RISING_FAST, Trend.of(f.copy(hours = f.hours.map { it.copy(pressure = 1010 + (it.time - now.epochSecond) / 3600.0 * 1.4) }), now))
        assertEquals(Trend.STEADY, Trend.of(f.copy(hours = f.hours.map { it.copy(pressure = 1010.0) }), now))
        assertNull(Trend.of(f.copy(hours = emptyList()), now))
    }

    @Test fun theCurveStaysBetweenItsPoints() {
        val y = floatArrayOf(0f, 1f, 1f, 0.2f, 0.9f)
        val m = tangents(y)
        assertEquals("flat at a peak", 0f, m[3])
        for (i in 0 until y.size - 1) for (k in 0..10) {
            val t = k / 10f
            val v = (2 * t * t * t - 3 * t * t + 1) * y[i] + (t * t * t - 2 * t * t + t) * m[i] + (-2 * t * t * t + 3 * t * t) * y[i + 1] + (t * t * t - t * t) * m[i + 1]
            assertTrue("$i $t: $v", v >= minOf(y[i], y[i + 1]) - 1e-4 && v <= maxOf(y[i], y[i + 1]) + 1e-4)
        }
    }

    @Test fun rainHasThreeSteps() {
        assertEquals(0f, rainLevel(0.0)); assertEquals(1 / 3f, rainLevel(2.5), 1e-6f); assertEquals(2 / 3f, rainLevel(7.6), 1e-6f); assertEquals(1f, rainLevel(80.0), 1e-6f)
    }

    @Test fun daysAreNamed() {
        val days = f.daysFrom(now, 14)
        assertEquals(14, days.size)
        assertEquals("Today", DayWords.name(f, days[0], now)); assertEquals("Tomorrow", DayWords.name(f, days[1], now)); assertEquals("Thursday", DayWords.name(f, days[2], now))
        assertEquals("Tue, Dec 29", DayWords.name(f, days[7], now))
        // Just after midnight in Pittsburgh it is still yesterday in Hawaii; the place counts.
        assertEquals("Today", DayWords.name(f, f.daysFrom(Instant.parse("2026-12-23T05:10:00Z"), 1)[0], Instant.parse("2026-12-23T05:10:00Z")))
    }
}
