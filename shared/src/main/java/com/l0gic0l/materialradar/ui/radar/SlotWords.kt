package com.l0gic0l.materialradar.ui.radar

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.radar.Slot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the timeline says. */
object SlotWords {
    /** The time of the picture on show, and what that is seen from now, in hours and minutes unless it has to be [brief]. Where there is no picture, there is no time. */
    fun of(state: LoopState, now: Instant, units: Units, zone: ZoneId, brief: Boolean = false): Pair<String, String> {
        fun span(seconds: Long) = if (brief) halves(seconds) else Words.minutes(seconds)
        val slot = state.slot?.takeIf { state.problem == null || state.index in state.seen } ?: return when {
            state.problem == null -> "Loading" to ""
            !brief -> "No radar" to "It tries again by itself"
            else -> "No radar" to if (state.problem == Problem.OFFLINE) state.problem.label else "Trying again"
        }
        val at = Instant.ofEpochSecond(slot.time).atZone(zone)
        val away = slot.time - now.epochSecond
        val sub = when {
            state.mode is Mode.Past -> DATE.format(at)
            slot.ahead -> "Forecast, in ${span(away.coerceAtLeast(300))}"
            state.index == state.newest && -away < 15 * 60 -> "Live, ${(-away / 60).coerceAtLeast(0)} min old"
            -away >= 100 * 60 -> "${span(-away)} ago"
            else -> "${-away / 60} min ago"
        }
        return units.time(at) to sub
    }

    /** "45 min", "1 h", "1½ h". */
    private fun halves(seconds: Long): String {
        val half = (seconds / 1800.0).roundToInt()
        return if (seconds < 55 * 60) Words.minutes(seconds) else "${half / 2}${if (half % 2 == 1) "½" else ""} h"
    }

    /** Which slots get a label below the timeline, about [most] of them: now, and whole hours that keep clear of each other. */
    fun ticks(slots: List<Slot>, newest: Int, units: Units, zone: ZoneId, most: Int, live: Boolean = true): List<Pair<Int, String>> {
        if (slots.size < 2) return emptyList()
        val gap = (slots.size + most - 1) / most
        val taken = mutableListOf<Pair<Int, String>>()
        if (live && newest in slots.indices) taken += newest to "Now"
        for (hours in listOf(1, 2, 3, 6)) {
            val whole = slots.indices.filter { i ->
                val at = Instant.ofEpochSecond(slots[i].time).atZone(zone)
                at.minute == 0 && (at.hour + 1) % hours == 0 && taken.none { abs(it.first - i) < gap } && i >= gap / 2 && i < slots.size - gap / 3
            }
            if (whole.zipWithNext().any { (a, b) -> b - a < gap }) continue
            return (taken + whole.map { it to units.hour(Instant.ofEpochSecond(slots[it].time).atZone(zone)) }).sortedBy { it.first }
        }
        return taken
    }

    private val DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
}
