package com.l0gic0l.materialradar.radar

import android.os.SystemClock
import kotlin.math.ceil
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay

/** How the loop plays: from picture to picture in time with what they show, with a rest at the last one, and from there back to the first. */
internal class Playhead {
    /** Where it is: the time of a picture, or one between two of them. */
    var time = 0.0

    /** How much of the first picture is already seen in the last one, on the way back; else 0. */
    var fade = 0f

    /** The time of the picture it comes back from. Others may have joined behind it since. */
    var end = 0.0
        private set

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
            // Nowhere else: where the radar ends and the forecast begins, the storms are in the middle of their way.
            if (b == stops.last()) return END
        }
        // There is no way from the last picture to the first one that anything could have moved. One fades into the other.
        if (fade == 0f) end = time
        fade += (left / FADE).toFloat()
        if (fade >= 0.5f) time = stops.first().time.toDouble()
        if (fade >= 1f) fade = 0f
        return 0
    }

    /** Milliseconds to stay at a picture before it goes on from there: at the newest one, and at the end. */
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

        /**
         * Milliseconds from [a] to [b]. What was measured goes by as fast with many pictures as with few, and so does the
         * way from there into the forecast; the forecast itself goes in steps, however long they are.
         */
        fun leg(a: Stop, b: Stop, stops: List<Stop>, pace: Float): Double {
            val steps = if (!a.ahead) (b.time - a.time) / 300.0 else (b.time - a.time) / (stops.filter { it.ahead }.zipWithNext { c, d -> d.time - c.time }.minOrNull() ?: 900L).toDouble()
            return 1000 / pace * steps.coerceIn(if (b.ahead) 1.0 else 0.0, 3.0)
        }
    }
}

/** The frames of a display, and the clock they come by, in milliseconds. */
interface Frames {
    val now: Double

    /** Waits for the next one, and says when it is. */
    suspend fun next(): Double

    object OfThisDevice : Frames {
        override val now get() = SystemClock.uptimeMillis().toDouble()
        override suspend fun next() = awaitFrame() / 1e6
    }
}

/**
 * Beats thirty times a second, always together with a frame of the display: by any other clock some pictures would be
 * seen for longer than others. Whoever is not ready for a beat gets the next one.
 */
internal class Beat(private val display: Frames) {
    /** When the last beat was to be, or when the next one is. */
    private var due = display.now

    /** The frame that the last beat came with. */
    private var seen = due

    /** Goes on to the next beat that can be kept, and says how many milliseconds after the last one that is. */
    fun next(): Double {
        val late = display.now - seen
        // After a long break it goes on where it was, and not somewhere else.
        if (late > BREAK) { due = display.now + TICK; return TICK }
        val last = due
        due = seen + maxOf(1.0, ceil(late / TICK)) * TICK
        return due - last
    }

    suspend fun wait() {
        // Nobody needs to get up for the frames before.
        (due - display.now - TICK / 2).toLong().let { if (it > 0) delay(it) }
        do seen = display.next() while (seen < due - EARLY)
    }

    suspend fun rest(ms: Long) {
        due = maxOf(due, seen) + ms
        wait()
    }

    private companion object {
        const val TICK = 1000.0 / 30
        const val BREAK = 300

        /** So many milliseconds before its time a frame will do. */
        const val EARLY = 3
    }
}
