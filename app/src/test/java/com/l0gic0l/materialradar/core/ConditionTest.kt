package com.l0gic0l.materialradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditionTest {
    @Test fun everyCodeOfTheServiceHasAName() {
        val codes = listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)
        for (code in codes) assertTrue("$code", Condition.of(code).label(day = true).isNotBlank())
    }

    @Test fun namesFollowTheSun() {
        assertEquals("Sunny", Condition.of(0).label(day = true))
        assertEquals("Clear", Condition.of(0).label(day = false))
        assertEquals("Mostly sunny", Condition.of(1).label(day = true))
        assertEquals("Mostly clear", Condition.of(1).label(day = false))
    }

    @Test fun strengthAndKind() {
        assertEquals("Light rain", Condition.of(61).label(true))
        assertEquals("Heavy rain", Condition.of(65).label(true))
        assertEquals("Heavy showers", Condition.of(82).label(true))
        assertEquals("Light snow", Condition.of(71).label(true))
        assertEquals("Snow showers", Condition.of(86).label(true))
        assertEquals("Freezing rain", Condition.of(66).label(true))
        assertEquals("Thunderstorms", Condition.of(95).label(true))
        assertEquals("Thunderstorms with hail", Condition.of(99).label(true))
        assertEquals(Sky.SNOW, Condition.of(85).sky)
        assertEquals(3, Condition.of(65).strength)
    }

    /** A service that adds a code must not break the app. */
    @Test fun anUnknownCodeIsCloudy() = assertEquals(Sky.CLOUDY, Condition.of(1234).sky)

    @Test fun wetAndFrozen() {
        assertTrue(Condition.of(80).wet)
        assertTrue(Condition.of(71).wet && Condition.of(71).frozen)
        assertTrue(Condition.of(66).wet && Condition.of(66).frozen)
        assertTrue(!Condition.of(3).wet)
    }
}
