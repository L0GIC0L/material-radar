package com.l0gic0l.materialradar.core

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitsTest {
    private val us = Units.forLocale(Locale.US, h24 = false)
    private val metric = Units.forLocale(Locale.GERMANY, h24 = true)

    @Test fun localesStartWithTheirOwnUnits() {
        assertEquals(Units(TempUnit.F, SpeedUnit.MPH, PressureUnit.INHG, RainUnit.INCH, DistanceUnit.MILES, false), us)
        assertEquals(Units(TempUnit.C, SpeedUnit.KMH, PressureUnit.HPA, RainUnit.MM, DistanceUnit.KM, true), metric)
        // Britain drives in miles but reads the thermometer in Celsius.
        assertEquals(Units(TempUnit.C, SpeedUnit.MPH, PressureUnit.HPA, RainUnit.MM, DistanceUnit.MILES, true), Units.forLocale(Locale.UK, true))
    }

    @Test fun temperatures() {
        assertEquals("72°", us.temp(22.2))
        assertEquals("22°", metric.temp(22.2))
        assertEquals("−4°", us.temp(-20.0))
        // Never "−0°".
        assertEquals("0°", metric.temp(-0.3))
        // A difference has no 32 in it.
        assertEquals(9.0, us.degrees(5.0), 1e-9)
    }

    @Test fun windAndBeaufort() {
        assertEquals("22 mph", us.speed(10.0))
        assertEquals("36 km/h", metric.speed(10.0))
        assertEquals("19 kn", metric.copy(speed = SpeedUnit.KNOTS).speed(10.0))
        val bft = metric.copy(speed = SpeedUnit.BEAUFORT)
        assertEquals(listOf("0 Bft", "3 Bft", "8 Bft", "12 Bft"), listOf(0.2, 4.0, 19.0, 40.0).map(bft::speed))
    }

    @Test fun pressureRainAndSnow() {
        assertEquals("29.92 inHg", us.pressure(1013.25))
        assertEquals("1013 hPa", metric.pressure(1013.25))
        assertEquals("0.12 in", us.rain(3.0))
        assertEquals("1.5 in", us.rain(38.1))
        assertEquals("3 mm", metric.rain(3.0))
        assertEquals("0.4 mm", metric.rain(0.4))
        assertEquals("0 in", us.rain(0.0))
        // Less than can be shown is still more than nothing.
        assertEquals("<0.01 in", us.rain(0.1))
        assertEquals("2.4 in", us.snow(6.1))
        assertEquals("6 cm", metric.snow(6.1))
        assertEquals("0.5 cm", metric.snow(0.5))
    }

    @Test fun distances() {
        assertEquals("10 mi", us.distance(16093.0))
        assertEquals("0.5 mi", us.distance(805.0))
        assertEquals("16 km", metric.distance(16093.0))
        assertEquals("800 m", metric.distance(805.0))
    }

    @Test fun clocks() {
        val t = ZonedDateTime.of(2026, 12, 22, 15, 5, 0, 0, ZoneId.of("America/New_York"))
        assertEquals("3:05 PM", us.time(t))
        assertEquals("15:05", metric.time(t))
        assertEquals("3 PM", us.hour(t))
        assertEquals("15", metric.hour(t))
        assertEquals("12 AM", us.hour(t.withHour(0)))
        assertEquals("00", metric.hour(t.withHour(0)))
    }
}
