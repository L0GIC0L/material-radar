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
        assertEquals("the time is exact, so the rest can be short", "12:00 AM" to "Forecast, in 4½ h", at(32))
        assertEquals("the day matters then", "7:12 PM" to "December 22, 2026", at(12, Mode.Past(now)))
        assertEquals("Loading" to "", SlotWords.of(LoopState(), now, units, zone))
        assertEquals("No radar" to "Trying again", SlotWords.of(LoopState(problem = Problem.OFFLINE), now, units, zone))
    }

    /** Which pictures there are is known from before, but none of them came. */
    @Test fun withoutAPictureItIsNotLive() {
        val offline = LoopState(slots = slots, index = 12, newest = 12, problem = Problem.OFFLINE)
        fun say(state: LoopState, why: Boolean = false) = SlotWords.of(state, now, units, zone, why)
        assertEquals("a phone has the reason on the map", "No radar" to "Trying again", say(offline))
        assertEquals("a watch has no other room for it", "No radar" to "No connection", say(offline, why = true))
        assertEquals("No radar" to "Trying again", say(offline.copy(problem = Problem.BUSY), why = true))
        assertEquals("No radar" to "No connection", say(LoopState(problem = Problem.OFFLINE), why = true))
        assertEquals("a picture that is there is worth looking at", "7:12 PM" to "Live, 3 min old", say(offline.copy(seen = setOf(12))))
    }

    @Test fun hoursAreSaidInHalves() {
        assertEquals("Forecast, in 30 min", at(15).second)
        assertEquals("Forecast, in 1 h", at(17).second)
        assertEquals("Forecast, in 1½ h", at(19).second)
        assertEquals("to the nearest half hour", "Forecast, in 4½ h", at(31).second)
        assertEquals("Forecast, in 5 h", at(33).second)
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
