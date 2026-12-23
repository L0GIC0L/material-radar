package com.l0gic0l.materialradar.ui.radar

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.radar.Slot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** What the timeline says. */
internal object SlotWords {
    /** The time of the picture on show, and what that is seen from now. */
    fun of(state: LoopState, now: Instant, units: Units, zone: ZoneId): Pair<String, String> {
        val slot = state.slot ?: return if (state.problem != null) "No radar" to "It tries again by itself" else "Loading" to ""
        val at = Instant.ofEpochSecond(slot.time).atZone(zone)
        val away = slot.time - now.epochSecond
        val sub = when {
            state.mode is Mode.Past -> DATE.format(at)
            slot.ahead -> "Forecast, in ${Words.minutes(away.coerceAtLeast(300))}"
            state.index == state.newest && -away < 15 * 60 -> "Live, ${(-away / 60).coerceAtLeast(0)} min old"
            -away >= 100 * 60 -> "${Words.minutes(-away)} ago"
            else -> "${-away / 60} min ago"
        }
        return units.time(at) to sub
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
