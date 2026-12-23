package com.l0gic0l.materialradar.radar

import kotlin.math.ceil
import kotlinx.coroutines.delay

/** How the loop plays: from picture to picture in time with what they show, with a rest where one wants to look, and from the last one back to the first. */
internal class Playhead {
    /** Where it is: the time of a picture, or one between two of them. */
    var time = 0.0

    /** How much of the first picture is already seen in the last one, on the way back; else 0. */
    var fade = 0f

    /** Goes on for [ms] over the [stops] at a [pace] of so many steps per second, and says how long it rests where it then is. */
    fun go(ms: Double, stops: List<Stop>, pace: Float): Long {
        if (stops.isEmpty()) return IDLE
        var left = ms
        while (fade == 0f) {
            val i = stops.indexOfFirst { it.time > time }
            if (i < 0) break
            val b = stops[i]
            if (i > 0) {
                val a = stops[i - 1]
                val whole = leg(a, b, stops, pace)
                val needs = (b.time - time) / (b.time - a.time) * whole
                if (left < needs) { time += left / whole * (b.time - a.time); return 0 }
                left -= needs
            }
            time = b.time.toDouble()
            rest(stops).let { if (it > 0) return it }
        }
        // There is no way from the last picture to the first one that anything could have moved. One fades into the other.
        fade += (left / FADE).toFloat()
        if (fade >= 0.5f) time = stops.first().time.toDouble()
        if (fade >= 1f) fade = 0f
        return 0
    }

    /** Milliseconds to stay at a picture: at the newest one, and at the end. */
    fun rest(stops: List<Stop>): Long = when (time) {
        stops.lastOrNull()?.time?.toDouble() -> END
        stops.lastOrNull { !it.ahead }?.time?.toDouble() -> NEWEST
        else -> 0
    }

    companion object {
        const val NEWEST = 600L
        const val END = 1200L

        /** Until there is something to play. */
        private const val IDLE = 200L
        private const val FADE = 300

        /** Milliseconds from [a] to [b]. What was measured goes by as fast with many pictures as with few; a forecast in steps, however long they are. */
        fun leg(a: Stop, b: Stop, stops: List<Stop>, pace: Float): Double {
            val steps = if (!b.ahead) (b.time - a.time) / 300.0 else (b.time - a.time) / (stops.filter { it.ahead }.zipWithNext { c, d -> d.time - c.time }.minOrNull() ?: 900L).toDouble()
            return 1000 / pace * steps.coerceIn(if (b.ahead) 1.0 else 0.0, 3.0)
        }
    }
}

/** Beats thirty times a second. Whoever is not ready for one gets the next. */
internal class Beat(private val uptime: () -> Long) {
    private val start = uptime()

    /** When the last beat was, or will be. */
    private var due = 0.0
    private var waited = 0.0

    /** At least as late as was waited for. */
    private val now get() = maxOf(waited, (uptime() - start).toDouble())

    /** Goes on to the next beat that can be kept, and says how many milliseconds after the last one that is. */
    fun next(): Double {
        val late = now - due
        // After a long break it goes on where it was, and not somewhere else.
        if (late > BREAK) due = now
        val step = if (late > BREAK) TICK else maxOf(1.0, ceil(late / TICK)) * TICK
        due += step
        return step
    }

    suspend fun wait() {
        val ms = ceil(due - now).toLong()
        if (ms > 0) delay(ms)
        waited = maxOf(waited, due)
    }

    suspend fun rest(ms: Long) {
        due = maxOf(due, now) + ms
        wait()
    }

    private companion object {
        const val TICK = 1000.0 / 30
        const val BREAK = 300
    }
}
