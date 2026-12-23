package com.l0gic0l.materialradar.data

import java.time.Instant
import kotlin.math.roundToInt

enum class Activity(val label: String, /** Hours it takes, to look for that many good ones in a row. */ val hours: Int) {
    RUNNING("Running", 2), CYCLING("Cycling", 3), WALKING("Walking", 2), GARDEN("Yard work", 3), PICNIC("Cookout", 3), LAUNDRY("Drying laundry", 4), CAR_WASH("Car wash", 1), STARGAZING("Stargazing", 2),
}

/** How well today suits an activity: a [score] of up to 100 for its best hours, and what holds it back. */
data class Outlook(val activity: Activity, val score: Int, val from: Long, val to: Long, val reason: String?)

/** Scores from the forecast: every hour loses points for what gets in the way, and the best stretch counts. */
object Activities {
    fun today(f: Forecast, t: Instant): List<Outlook> {
        val today = f.daysFrom(t, 1).firstOrNull() ?: return emptyList()
        val ahead = f.hoursFrom(t)
        return Activity.entries.mapNotNull { a ->
            // Stars are out until the morning after; the rest is for today.
            val hours = if (a == Activity.STARGAZING) ahead.take(24).filter { !it.day } else f.hoursOf(today).filter { it.time >= ahead.first().time && it.day }
            best(a, hours, f)
        }
    }

    private fun best(a: Activity, hours: List<Hour>, f: Forecast): Outlook? {
        if (hours.size < minOf(a.hours, 2)) return null
        val scored = hours.map { it to losses(a, it, f) }
        val stretch = scored.windowed(minOf(a.hours, scored.size)).maxBy { w -> w.sumOf { (_, l) -> (100 - l.values.sum()).coerceAtLeast(0.0) } }
        val score = stretch.map { (_, l) -> (100 - l.values.sum()).coerceIn(0.0, 100.0) }.average().roundToInt()
        val total = mutableMapOf<String, Double>()
        for ((_, l) in stretch) for ((why, points) in l) total.merge(why, points, Double::plus)
        val worst = total.maxByOrNull { it.value }?.takeIf { it.value / stretch.size >= 10 }?.key
        return Outlook(a, score, stretch.first().first.time, stretch.last().first.time + 3600, worst)
    }

    /** Points lost in an hour, by what costs them. */
    private fun losses(a: Activity, h: Hour, f: Forecast): Map<String, Double> {
        val out = mutableMapOf<String, Double>()
        fun lose(why: String, points: Double) { if (points > 0) out[why] = points }
        val snow = h.snow > 0
        val rain = when { h.rain >= 0.1 -> 45 + h.rain * 20; else -> ((h.chance ?: 0) - 25).coerceAtLeast(0) * 0.5 }
        lose(if (snow) "Snow" else "Rain", rain * if (a == Activity.LAUNDRY || a == Activity.PICNIC) 1.4 else 1.0)
        if (h.code >= 95) lose("Storms", 60.0)
        if (a == Activity.STARGAZING) {
            lose("Clouds", h.cloud * 0.95)
            return out
        }
        // The comfortable range, and points for each degree outside it.
        val (cold, hot) = when (a) { Activity.RUNNING -> 2.0 to 21.0; Activity.CYCLING -> 8.0 to 27.0; Activity.WALKING -> 5.0 to 27.0; Activity.GARDEN -> 7.0 to 27.0; Activity.PICNIC -> 16.0 to 31.0; Activity.LAUNDRY -> 8.0 to 45.0; else -> 3.0 to 45.0 }
        lose("Cold", (cold - h.feels) * 3)
        lose("Hot", (h.feels - hot) * 4)
        val calm = when (a) { Activity.CYCLING -> 5.0; Activity.PICNIC -> 6.0; Activity.LAUNDRY -> 11.0; Activity.CAR_WASH -> 12.0; else -> 8.0 }
        lose("Windy", maxOf((h.wind - calm) * 7, ((h.gust ?: 0.0) - calm * 1.7) * 4))
        if (a != Activity.LAUNDRY && a != Activity.CAR_WASH) lose("Strong sun", ((h.uv ?: 0.0) - 7) * 6)
        if (a == Activity.LAUNDRY) lose("Damp air", (h.humidity - 70) * 1.2)
        // A clean car is wasted when it rains before the next day is over.
        if (a == Activity.CAR_WASH) lose("Rain later", f.hours.filter { it.time > h.time && it.time <= h.time + 36 * 3600 }.sumOf { it.rain }.let { if (it >= 0.3) 25 + it * 6 else 0.0 })
        return out
    }
}
