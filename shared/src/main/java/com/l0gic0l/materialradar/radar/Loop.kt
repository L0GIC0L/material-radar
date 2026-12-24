package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.data.RadarPrefs
import kotlin.math.abs

/** A stop on the timeline: a picture that was measured, or one that lies [ahead]. */
data class Slot(val moment: Moment, val ahead: Boolean) {
    val time get() = moment.time
}

/** Which pictures make up the loop. */
object Loop {
    fun build(measured: List<Moment>, forecast: List<Moment>, prefs: RadarPrefs): List<Slot> {
        val newest = measured.lastOrNull() ?: return emptyList()
        val step = prefs.step.minutes * 60L
        // At round times, so that a new picture replaces one instead of moving them all; and the newest, whenever it is.
        val past = (0..prefs.length.minutes * 60L / step).map { newest.time / step * step - it * step }.filter { newest.time - it in step / 2..prefs.length.minutes * 60L + step / 2 }
            .mapNotNull { wanted -> measured.minBy { abs(it.time - wanted) }.takeIf { abs(it.time - wanted) <= step * 3 / 4 } }.plus(newest).distinct().sortedBy { it.time }
        return past.map { Slot(it, false) } + ahead(newest.time, forecast, prefs.ahead.hours)
    }

    /** The forecast in quarters of an hour, or in halves when it goes far. */
    private fun ahead(from: Long, forecast: List<Moment>, hours: Int): List<Slot> {
        val step = if (hours > 6) 1800L else 900L
        val after = forecast.filter { it.time > from + 300 && it.time <= from + hours * 3600L }
        return after.filter { (it.time - after.first().time) % step == 0L }.map { Slot(it, true) }
    }

    /** The time at a place on the timeline, also between two slots. */
    fun time(slots: List<Slot>, at: Float): Double {
        val i = at.toInt().coerceIn(slots.indices)
        val from = slots[i].time
        return from + (at.toDouble() - i) * ((slots.getOrNull(i + 1)?.time ?: from) - from)
    }

    /** The place on the timeline that belongs to a [time]. */
    fun place(slots: List<Slot>, time: Double): Float {
        val i = slots.indexOfLast { it.time <= time }
        if (i < 0 || i == slots.lastIndex) return maxOf(i, 0).toFloat()
        return (i + (time - slots[i].time) / (slots[i + 1].time - slots[i].time)).toFloat()
    }

    /** The one nearest to [time], unless it is more than [most] seconds away. */
    fun nearest(moments: List<Moment>, time: Long, most: Long): Moment? = moments.minByOrNull { abs(it.time - time) }?.takeIf { abs(it.time - time) <= most }
}
