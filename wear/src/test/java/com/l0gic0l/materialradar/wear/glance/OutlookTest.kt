package com.l0gic0l.materialradar.wear.glance

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What tiles and complications are drawn from, hour by hour. */
class OutlookTest {
    private val f = Fixtures.pittsburgh
    private val now = Fixtures.recorded

    private fun Instant.clock() = atZone(f.zoneId).toLocalTime().toString()

    @Test fun theRestOfThisHourAndThenEachOfTheNext() {
        val spans = f.hoursAhead(now, 4)
        assertEquals(listOf("19:20", "20:00", "21:00", "22:00"), spans.map { it.start.clock() })
        assertEquals(listOf("20:00", "21:00", "22:00", "23:00"), spans.map { it.end.clock() })
    }

    @Test fun noFurtherThanTheForecastReaches() {
        val last = Instant.ofEpochSecond(f.hours.last().time)
        assertEquals(2, f.hoursAhead(last.minusSeconds(1800), 12).size)
        assertEquals(emptyList<Span>(), f.hoursAhead(last.plusSeconds(7200), 12))
    }

    @Test fun todayAndThenEachOfTheNextDays() {
        val spans = f.daysAhead(now, 3)
        assertEquals(listOf("19:20", "00:00", "00:00"), spans.map { it.start.clock() })
        assertEquals(listOf(22, 23, 24), spans.map { it.start.atZone(f.zoneId).dayOfMonth })
        assertEquals("00:00", spans.last().end.clock())
        assertEquals(emptyList<Span>(), f.daysAhead(Instant.ofEpochSecond(f.days.last().time).plusSeconds(200_000), 3))
    }

    @Test fun theChanceOfRainIsTheHighestOfTheNextTwelveHours() {
        val wet = Fixtures.forecast { h, d -> copy(chance = if (d == 0 && h == 20) 70 else if (d == 1 && h == 3) 90 else 10) }
        assertEquals("from noon until midnight", 70, wet.wettestAhead(Fixtures.at(12))?.chance)
        assertEquals(90, wet.wettestAhead(Fixtures.at(16))?.chance)
        assertEquals("what is over does not count", 90, wet.wettestAhead(Fixtures.at(21))?.chance)
        assertNull(Fixtures.forecast { _, _ -> copy(chance = null) }.wettestAhead(Fixtures.at(12)))
    }

    @Test fun whenToFetch() {
        fun state(minutes: Int = 60) = AppState(UiPrefs(refreshMinutes = minutes), places = listOf(home, away))
        fun known(minutesAgo: Long) = mapOf(home.id to Report(home.at, f.copy(fetchedAt = now.epochSecond - minutesAgo * 60)))
        assertFalse("without a place there is nothing to fetch", stale(AppState(), emptyMap(), now))
        assertTrue("nothing is known yet", stale(state(), emptyMap(), now))
        assertTrue("not even if it is never to be done in the background", stale(state(0), emptyMap(), now))
        assertFalse(stale(state(), known(30), now))
        assertTrue("the system does not ask on the dot", stale(state(), known(56), now))
        assertFalse(stale(state(240), known(56), now))
        assertFalse("never means never", stale(state(0), known(5000), now))
        assertTrue("the clock was set back", stale(state(), known(-500), now))
        assertTrue("another place is first, and nothing is known of it", stale(state().copy(places = listOf(away, home)), known(5), now))
    }
}
