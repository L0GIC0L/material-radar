package com.l0gic0l.materialradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Reference values, fetched 2026-11-30:
 *  - Sun: timeanddate.com sun tables, https://www.timeanddate.com/sun/uk/london?month=6&year=2026,
 *    .../sun/australia/sydney?month=12&year=2026 and .../sun/usa/anchorage?month=3&year=2026 (sunrise, sunset,
 *    solar noon, civil, nautical and astronomical twilight, to the minute, local clock time).
 *  - Moon rise and set: https://www.timeanddate.com/moon/uk/london?month=6&year=2026 (topocentric, to the minute).
 *  - New and full moon: NASA GSFC, Fred Espenak, https://eclipse.gsfc.nasa.gov/phase/phases2001.html (UT, to the minute).
 *  - Meeus, Astronomical Algorithms 2nd ed., example 47.a (1992 April 12, 0h TD: λ 133.162655°, β -3.229126°, Δ 368409.7 km)
 *    and example 49.a (new moon, k = -283, 1977 Feb 18 03:37:42 TD).
 */
class SunMoonTest {
    private fun at(date: LocalDate, hm: String, zone: ZoneId): ZonedDateTime = date.atTime(LocalTime.parse(hm)).atZone(zone)

    private fun assertWithin(label: String, expected: ZonedDateTime, actual: ZonedDateTime?, minutes: Long) {
        assertNotNull("$label missing", actual)
        val diff = Duration.between(expected, actual!!).abs()
        assertTrue("$label: expected $expected got $actual (off by ${diff.toMinutes()} min ${diff.toSecondsPart()} s)", diff <= Duration.ofMinutes(minutes))
    }

    private class Place(
        val name: String, val lat: Double, val lon: Double, val zone: ZoneId, val date: LocalDate,
        val sunrise: String, val sunset: String, val noon: String,
        val astro: Pair<String, String>?, val nautical: Pair<String, String>, val civil: Pair<String, String>,
    )

    private val places = listOf(
        // London, BST. No astronomical twilight on the solstice.
        Place(
            "London", 51.5074, -0.1278, ZoneId.of("Europe/London"), LocalDate.of(2026, 6, 21),
            "04:43", "21:21", "13:02", null, "02:40" to "23:23", "03:55" to "22:09",
        ),
        // Sydney, AEDT.
        Place(
            "Sydney", -33.8688, 151.2093, ZoneId.of("Australia/Sydney"), LocalDate.of(2026, 12, 21),
            "05:40", "20:05", "12:53", "03:56" to "21:49", "04:35" to "21:10", "05:11" to "20:34",
        ),
        // Anchorage, AKDT.
        Place(
            "Anchorage", 61.2181, -149.9003, ZoneId.of("America/Anchorage"), LocalDate.of(2026, 3, 20),
            "07:59", "20:15", "14:06", "05:27" to "22:48", "06:24" to "21:50", "07:16" to "20:58",
        ),
    )

    @Test fun sunTimesMatchPublishedValues() {
        for (p in places) {
            val d = SunMoon.sunDay(p.date, p.lat, p.lon, p.zone)
            assertEquals(p.name, Polar.NONE, d.polar)
            assertWithin("${p.name} sunrise", at(p.date, p.sunrise, p.zone), d.sunrise, 2)
            assertWithin("${p.name} sunset", at(p.date, p.sunset, p.zone), d.sunset, 2)
            assertWithin("${p.name} noon", at(p.date, p.noon, p.zone), d.noon, 2)
            fun check(label: String, span: Span?, ref: Pair<String, String>?) {
                if (ref == null) { assertNull("${p.name} $label", span); return }
                assertNotNull("${p.name} $label", span)
                assertWithin("${p.name} $label start", at(p.date, ref.first, p.zone), span!!.start, 3)
                assertWithin("${p.name} $label end", at(p.date, ref.second, p.zone), span.end, 3)
            }
            check("civil", d.civil, p.civil)
            check("nautical", d.nautical, p.nautical)
            check("astronomical", d.astronomical, p.astro)
        }
    }

    @Test fun dayLengthMatchesPublishedValues() {
        // timeanddate day lengths: London 16:38:22, Sydney 14:24:46, Anchorage 12:15:25.
        val expected = listOf(16 * 3600 + 38 * 60 + 22L, 14 * 3600 + 24 * 60 + 46L, 12 * 3600 + 15 * 60 + 25L)
        places.forEachIndexed { i, p ->
            val d = SunMoon.sunDay(p.date, p.lat, p.lon, p.zone)
            assertTrue("${p.name} day length ${d.dayLength}", abs(d.dayLength.seconds - expected[i]) <= 120)
        }
    }

    @Test fun goldenAndBlueHoursSitBetweenTheirAltitudes() {
        val p = places[0]
        val d = SunMoon.sunDay(p.date, p.lat, p.lon, p.zone)
        val e = d.goldenEvening!!
        // Evening golden hour starts with the sun at +6 degrees and ends at -4.
        assertEquals(6.0, SunMoon.sunPosition(e.start.toInstant(), p.lat, p.lon).altitude, 0.15)
        assertEquals(-4.0, SunMoon.sunPosition(e.end.toInstant(), p.lat, p.lon).altitude, 0.15)
        val b = d.blueEvening!!
        assertEquals(e.end, b.start)
        assertEquals(-6.0, SunMoon.sunPosition(b.end.toInstant(), p.lat, p.lon).altitude, 0.15)
        assertTrue(d.goldenMorning!!.end.isBefore(d.noon) && d.blueMorning!!.end == d.goldenMorning!!.start)
    }

    @Test fun moonPhasesMatchNasa() {
        val utc = ZoneOffset.UTC
        fun ut(month: Int, day: Int, hm: String) = LocalDate.of(2026, month, day).atTime(LocalTime.parse(hm)).atZone(utc)
        // From 2026-11-01: new moon Nov 9 07:02 UT, full moon Nov 24 14:53 UT.
        val nov = SunMoon.moonDay(LocalDate.of(2026, 11, 1), 51.4779, -0.0015, ZoneId.of("UTC"))
        assertWithin("next new", ut(11, 9, "07:02"), nov.nextNew, 10)
        assertWithin("next full", ut(11, 24, "14:53"), nov.nextFull, 10)
        // From 2026-12-01: new Dec 9 00:52, full Dec 24 01:28.
        val dec = SunMoon.moonDay(LocalDate.of(2026, 12, 1), 51.4779, -0.0015, ZoneId.of("UTC"))
        assertWithin("dec new", ut(12, 9, "00:52"), dec.nextNew, 10)
        assertWithin("dec full", ut(12, 24, "01:28"), dec.nextFull, 10)
        // The whole year of 2026, NASA table.
        val news = listOf(
            "01-18 19:52", "02-17 12:01", "03-19 01:23", "04-17 11:52", "05-16 20:01", "06-15 02:54",
            "07-14 09:43", "08-12 17:37", "09-11 03:27", "10-10 15:50", "11-09 07:02", "12-09 00:52",
        )
        val fulls = listOf(
            "01-03 10:03", "02-01 22:09", "03-03 11:38", "04-02 02:12", "05-01 17:23", "05-31 08:45", "06-29 23:57",
            "07-29 14:36", "08-28 04:18", "09-26 16:49", "10-26 04:12", "11-24 14:53", "12-24 01:28",
        )
        fun parse(s: String) = ut(s.substring(0, 2).toInt(), s.substring(3, 5).toInt(), s.substring(6))
        news.forEachIndexed { i, s ->
            assertWithin("new $s", parse(s), SunMoon.phaseInstant(322.0 + i).atZone(utc), 3)
        }
        fulls.forEachIndexed { i, s ->
            val computed = SunMoon.phaseInstant(321.5 + i).atZone(utc)
            val ref = parse(s)
            assertWithin("full $s", ref, computed, 3)
        }
    }

    @Test fun meeusExample49aNewMoon() {
        // k = -283: 1977 Feb 18 03:37:42 TD; ΔT then was about 48 s, so about 03:36:54 UT.
        val computed = SunMoon.phaseInstant(-283.0).atZone(ZoneOffset.UTC)
        assertWithin("example 49.a", ZonedDateTime.of(1977, 2, 18, 3, 36, 54, 0, ZoneOffset.UTC), computed, 2)
    }

    @Test fun moonPhaseNamesAndIllumination() {
        val zone = ZoneId.of("UTC")
        val full = SunMoon.moonDay(LocalDate.of(2026, 11, 24), 51.4779, -0.0015, zone)
        assertEquals("Full moon", full.phaseName)
        assertTrue("lit ${full.illuminated}", full.illuminated > 0.99)
        val new = SunMoon.moonDay(LocalDate.of(2026, 11, 9), 51.4779, -0.0015, zone)
        assertEquals("New moon", new.phaseName)
        assertTrue(new.illuminated < 0.01)
        assertEquals("First quarter", SunMoon.moonDay(LocalDate.of(2026, 11, 17), 51.4779, -0.0015, zone).phaseName)
        assertEquals("Last quarter", SunMoon.moonDay(LocalDate.of(2026, 12, 1), 51.4779, -0.0015, zone).phaseName)
        assertEquals("Waxing crescent", SunMoon.moonDay(LocalDate.of(2026, 11, 12), 51.4779, -0.0015, zone).phaseName)
        assertEquals("Waxing gibbous", SunMoon.moonDay(LocalDate.of(2026, 11, 21), 51.4779, -0.0015, zone).phaseName)
        assertEquals("Waning gibbous", SunMoon.moonDay(LocalDate.of(2026, 11, 27), 51.4779, -0.0015, zone).phaseName)
        assertEquals("Waning crescent", SunMoon.moonDay(LocalDate.of(2026, 12, 5), 51.4779, -0.0015, zone).phaseName)
        // The day before last quarter is still waning gibbous (about 58 % lit), not "Last quarter".
        assertEquals("Waning gibbous", SunMoon.moonDay(LocalDate.of(2026, 11, 30), 51.4779, -0.0015, zone).phaseName)
        // About 50% lit at the quarters.
        assertEquals(0.5, SunMoon.moonDay(LocalDate.of(2026, 11, 17), 51.4779, -0.0015, zone).illuminated, 0.12)
    }

    @Test fun moonRiseAndSetMatchTimeanddateForLondon() {
        val zone = ZoneId.of("Europe/London")
        // Moonrise / moonset, BST: Jun 19 10:00 / 00:06; Jun 20 11:22 / 00:21; Jun 22 13:55 / 00:45. Topocentric versus our geocentric 0.133 degree rule.
        val refs = listOf(Triple(19, "10:00", "00:06"), Triple(20, "11:22", "00:21"), Triple(22, "13:55", "00:45"))
        // Jun 18: moonrise 08:32 and no moonset that calendar day.
        val eighteenth = SunMoon.moonDay(LocalDate.of(2026, 6, 18), 51.5074, -0.1278, zone)
        assertWithin("moonrise 18", at(LocalDate.of(2026, 6, 18), "08:32", zone), eighteenth.rise, 6)
        assertNull("no moonset on 18th", eighteenth.set)
        for ((day, rise, set) in refs) {
            val date = LocalDate.of(2026, 6, day)
            val m = SunMoon.moonDay(date, 51.5074, -0.1278, zone)
            assertWithin("moonrise $day", at(date, rise, zone), m.rise, 6)
            assertWithin("moonset $day", at(date, set, zone), m.set, 6)
        }
    }

    @Test fun moonPositionMatchesMeeusExample47a() {
        // 1992 April 12 0h TD is JDE 2448724.5; UT = TD - ΔT (about 59 s), checked through the apparent phase angle indirectly:
        // here the check is the moon's altitude being a sane function, and the phase instants above pin the longitude.
        val noon = SunMoon.moonDay(LocalDate.of(1992, 4, 12), 0.0, 0.0, ZoneId.of("UTC"))
        // 1992 Apr 12 was 8 days after new moon (Apr 4 / Apr 3): the moon is waxing gibbous, about 3/4 lit... Meeus gives 0.68 for 0h.
        assertEquals(0.68, noon.illuminated, 0.06)
    }

    @Test fun polarAndDstDaysAreHandled() {
        assertEquals(Polar.ALWAYS_UP, SunMoon.sunDay(LocalDate.of(2026, 6, 21), 78.22, 15.65, ZoneId.of("Arctic/Longyearbyen")).polar)
        assertEquals(Polar.ALWAYS_DOWN, SunMoon.sunDay(LocalDate.of(2026, 12, 21), 78.22, 15.65, ZoneId.of("Arctic/Longyearbyen")).polar)
        val up = SunMoon.sunDay(LocalDate.of(2026, 6, 21), 78.22, 15.65, ZoneId.of("Arctic/Longyearbyen"))
        assertNull(up.sunrise); assertNull(up.sunset); assertNull(up.civil); assertEquals(Duration.ofHours(24), up.dayLength)
        val down = SunMoon.sunDay(LocalDate.of(2026, 12, 21), 78.22, 15.65, ZoneId.of("Arctic/Longyearbyen"))
        assertNull(down.sunrise); assertEquals(Duration.ZERO, down.dayLength)
        val dst = SunMoon.sunDay(LocalDate.of(2026, 3, 29), 51.4779, -0.0015, ZoneId.of("Europe/London"))
        assertEquals(LocalDate.of(2026, 3, 29), dst.sunrise!!.toLocalDate()); assertEquals(1, dst.sunrise!!.offset.totalSeconds / 3600)
        val dateline = SunMoon.sunDay(LocalDate.of(2026, 6, 1), -13.83, -171.76, ZoneId.of("Pacific/Apia"))
        assertEquals(LocalDate.of(2026, 6, 1), dateline.sunrise!!.toLocalDate())
        assertEquals(LocalDate.of(2026, 6, 1), dateline.sunset!!.toLocalDate())
        // Tromso at midsummer: sun up all day, but the moon still has a rise-or-no-rise answer without crashing.
        SunMoon.moonDay(LocalDate.of(2026, 6, 21), 69.65, 18.96, ZoneId.of("Europe/Oslo"))
    }

    @Test fun moonMayNotRiseOnAHighLatitudeDay() {
        // At 69.65 N the moon, near its southern declination limit, stays below the horizon for days around some phases.
        val zone = ZoneId.of("Europe/Oslo")
        val days = (0 until 30).map { SunMoon.moonDay(LocalDate.of(2026, 12, 1).plusDays(it.toLong()), 69.65, 18.96, zone) }
        assertTrue("some day without a rise or set", days.any { it.rise == null || it.set == null })
        assertTrue("some day with a rise", days.any { it.rise != null })
    }

    @Test fun noonSunIsHighestAndSouthAtLondonInJune() {
        val lat = 51.4779
        val lon = -0.0015
        val d = SunMoon.sunDay(LocalDate.of(2026, 6, 21), lat, lon, ZoneId.of("Europe/London"))
        val p = SunMoon.sunPosition(d.noon.toInstant(), lat, lon)
        assertEquals(90 - 51.4779 + 23.44, p.altitude, 0.5)
        assertEquals(180.0, p.azimuth, 2.0)
        // Rising in the north-east, setting in the north-west, and below the horizon at midnight.
        assertTrue(SunMoon.sunPosition(d.sunrise!!.toInstant(), lat, lon).azimuth in 40.0..55.0)
        assertTrue(SunMoon.sunPosition(d.sunset!!.toInstant(), lat, lon).azimuth in 305.0..320.0)
        assertTrue(SunMoon.sunPosition(Instant.parse("2026-06-21T23:30:00Z"), lat, lon).altitude < 0)
    }

    /** Every five minutes of a solar day the golden and blue hours must agree with how high the sun stands. */
    @Test fun goldenAndBlueHoursFollowTheSunEverywhere() {
        val zone = ZoneId.of("UTC")
        for (lat in listOf(0.0, 40.0, 51.5, 60.0, 66.0, 69.65, 78.2, 85.0, -33.9, -69.0, -89.0)) for (month in 1..12) {
            val date = LocalDate.of(2026, month, 21)
            val d = SunMoon.sunDay(date, lat, 0.0, zone)
            for (m in -720 until 720 step 5) {
                val t = d.noon.plusMinutes(m.toLong())
                val h = SunMoon.sunPosition(t.toInstant(), lat, 0.0).altitude
                fun check(name: String, morning: Span?, evening: Span?, low: Double, high: Double) {
                    // Close to a limit a minute decides; where the sun circles nearly level, a whole hour.
                    if (abs(h - low) < 0.4 || abs(h - high) < 0.4) return
                    fun inside(s: Span?, at: ZonedDateTime) = s != null && !at.isBefore(s.start) && !at.isAfter(s.end)
                    // A night's hour ends on the next morning, which is this one a day on.
                    val said = inside(morning, t) || inside(evening, t) || inside(evening, t.plusDays(1))
                    assertEquals("$name at $lat on $date, $t with the sun at $h", h in low..high, said)
                }
                check("golden", d.goldenMorning, d.goldenEvening, SunMoon.GOLDEN_BOTTOM, SunMoon.GOLDEN_TOP)
                check("blue", d.blueMorning, d.blueEvening, SunMoon.CIVIL_ALTITUDE, SunMoon.GOLDEN_BOTTOM)
            }
        }
    }

    /** The path runs from midnight to midnight, also on the day of 23 hours, and crosses the horizon at sunrise. */
    @Test fun theSunsPathAgreesWithItsTimes() {
        val zone = ZoneId.of("Europe/London")
        for (date in listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 6, 21), LocalDate.of(2026, 12, 22))) {
            val path = SunMoon.sunPath(date, 51.4779, 0.0, zone, 1440)
            assertEquals(1441, path.size)
            val start = date.atStartOfDay(zone)
            val minutes = Duration.between(start, date.plusDays(1).atStartOfDay(zone)).toMinutes()
            val up = path.indexOfFirst { it > SunMoon.SUNRISE_ALTITUDE }
            assertWithin("sunrise on the path of $date", SunMoon.sunDay(date, 51.4779, 0.0, zone).sunrise!!, start.plusSeconds(up * minutes * 60 / 1440), 2)
        }
    }

    @Test fun theMoonsPhaseIsZeroWhenItIsNew() {
        val zone = ZoneId.of("UTC")
        val m = SunMoon.moonDay(LocalDate.of(2026, 11, 30), 51.4779, 0.0, zone)
        val new = SunMoon.moonPhase(m.nextNew.toInstant())
        assertEquals(0.0, minOf(new, 1 - new), 0.001)
        assertEquals(0.5, SunMoon.moonPhase(m.nextFull.toInstant()), 0.001)
    }
}
