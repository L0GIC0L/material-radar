package com.l0gic0l.materialradar.ui.radar

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.radar.Moment
import com.l0gic0l.materialradar.radar.Slot
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SlotWordsTest {
    private val units = Units.forLocale(Locale.US, false)
    private val zone = ZoneId.of("America/New_York")
    private val newest = Instant.parse("2026-12-23T00:12:00Z").epochSecond
    private val now = Instant.ofEpochSecond(newest + 200)

    /** An hour back in steps of five minutes, six hours ahead in quarters. */
    private val slots = (12 downTo 1).map { Slot(Moment(newest / 300 * 300 - (it - 1) * 300, "x"), false) } + Slot(Moment(newest, "x"), false) + (1..24).map { Slot(Moment(newest / 900 * 900 + it * 900, "x"), true) }
    private fun at(index: Int, mode: Mode = Mode.Live) = SlotWords.of(LoopState(slots = slots, index = index, newest = 12, mode = mode), now, units, zone)

    @Test fun words() {
        assertEquals("7:12 PM" to "Live, 3 min old", at(12))
        assertEquals("6:40 PM" to "35 min ago", at(5))
        assertEquals("8:15 PM" to "Forecast, in 1 h", at(17))
        assertEquals("12:00 AM" to "Forecast, in 4 h 45 min", at(32))
        assertEquals("the day matters then", "7:12 PM" to "December 22, 2026", at(12, Mode.Past(now)))
        assertEquals("Loading" to "", SlotWords.of(LoopState(), now, units, zone))
        assertEquals("No radar" to "It tries again by itself", SlotWords.of(LoopState(problem = Problem.OFFLINE), now, units, zone))
    }

    @Test fun briefWords() {
        fun brief(index: Int) = SlotWords.of(LoopState(slots = slots, index = index, newest = 12), now, units, zone, brief = true).second
        assertEquals("Live, 3 min old", brief(12))
        assertEquals("35 min ago", brief(5))
        assertEquals("Forecast, in 30 min", brief(15))
        assertEquals("Forecast, in 1 h", brief(17))
        assertEquals("Forecast, in 1½ h", brief(19))
        assertEquals("to the nearest half hour", "Forecast, in 4½ h", brief(31))
        assertEquals("Forecast, in 5 h", brief(33))
    }

    @Test fun ticks() {
        val t = SlotWords.ticks(slots, 12, units, zone, 6)
        assertEquals("Now", t.first { it.first == 12 }.second)
        assertEquals(listOf("Now", "9 PM", "11 PM"), t.map { it.second })
        t.zipWithNext { a, b -> assert(b.first - a.first >= slots.size / 6) }
        // Two hours of the past have no "now".
        val past = (0..24).map { Slot(Moment(1369077300L + it * 300, "x"), false) }
        assertEquals(listOf("4 PM", "5 PM"), SlotWords.ticks(past, 24, units, zone, 5, live = false).map { it.second })
    }
}
