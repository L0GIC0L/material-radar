package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.Units
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/** The forecast in plain sentences. */
object Words {
    /** mm in a quarter of an hour that count as rain, and as heavy rain. */
    const val WET = 0.05
    private const val HEAVY = 1.9

    /** Gusts worth a warning, in m/s. */
    private const val STORMY = 13.5

    data class Rain(
        val title: String,
        /** As far as the forecast goes. */
        val dry: Boolean,
        /** It has begun already. */
        val falling: Boolean = false,
        /** Seconds from now until it starts or stops; null when it does not. */
        val until: Long? = null,
        val snow: Boolean = false,
    )

    fun versusYesterday(f: Forecast, t: Instant, units: Units): String? {
        val then = f.aDayBefore(t) ?: return null
        val now = f.hoursFrom(t).firstOrNull() ?: return null
        val difference = units.degrees(now.temp - then.temp).roundToInt()
        return if (abs(difference) < 2) "About the same as yesterday at this time" else "${abs(difference)}° ${if (difference > 0) "warmer" else "colder"} than yesterday at this time"
    }

    /** What the next two hours or so bring, or null when the forecast does not reach that far. */
    fun rainAhead(f: Forecast, t: Instant, units: Units): Rain? {
        val s = t.epochSecond
        val steps = f.steps.filter { it.time + STEP > s }
        if (steps.isEmpty()) return null
        val wet = steps.map { it.rain >= WET }
        val first = wet.indexOf(true)
        val hours = ((steps.last().time + STEP - s) / 3600.0).roundToInt().coerceAtLeast(1)
        val ahead = if (hours == 1) "hour" else "$hours hours"
        if (first < 0) return Rain("No rain in the next $ahead", dry = true)
        val snow = steps.filter { it.rain >= WET }.let { w -> w.sumOf { it.snow } * 1.43 > w.sumOf { it.rain } * 0.5 }
        val kind = if (snow) "Snow" else "Rain"
        if (first == 0) {
            // A dry quarter of an hour in the middle is a pause, not the end.
            val end = wet.indices.firstOrNull { i -> !wet[i] && !wet.getOrElse(i + 1) { false } } ?: return Rain("$kind for the next $ahead or more", dry = false, falling = true, snow = snow)
            val left = steps[end].time - s
            return Rain(if (left < 8 * 60) "$kind is about to stop" else "$kind stops in about ${minutes(left)}", dry = false, falling = true, until = left, snow = snow)
        }
        val wait = steps[first].time - s
        val peak = steps.drop(first).take(4).maxOf { it.rain }
        val what = if (peak >= HEAVY) "Heavy ${kind.lowercase()}" else kind
        return Rain(if (wait < 8 * 60) "$what is about to start" else "$what starts in about ${minutes(wait)}", dry = false, until = wait, snow = snow)
    }

    /** A day in a sentence or three. */
    fun day(f: Forecast, d: Day, units: Units): String {
        val hours = f.hoursOf(d)
        val wet = hours.filter { it.rain >= 0.1 && (it.chance ?: 100) >= 30 }
        val high = "a high of ${units.temp(d.high)}"
        val parts = mutableListOf<String>()
        if (wet.size >= 12) {
            parts += "${Condition.of(d.code).label(true)} most of the day, with $high."
        } else {
            val dry = hours.filter { it.day && it !in wet }.ifEmpty { hours.filter { it !in wet } }
            val usual = dry.groupingBy { Condition.of(it.code).sky }.eachCount().maxByOrNull { it.value }?.key ?: Condition.of(d.code).sky
            parts += "${Condition(usual).label(true)} with $high."
            if (wet.isNotEmpty()) {
                val kinds = wet.map { Condition.of(it.code).sky }
                val what = when { Sky.THUNDER in kinds -> "Thunderstorms"; kinds.count { it == Sky.SNOW } * 2 > kinds.size -> "Snow"; else -> "Rain" }
                val sure = if (wet.maxOf { it.chance ?: 100 } >= 60) "likely" else "possible"
                val (start, end) = wet.first().time to wet.last().time + 3600
                // If half of the hours in between are dry, these are showers and no rain that lasts.
                val often = if (wet.size * 2 <= (end - start) / 3600) " on and off" else ""
                parts += "$what $sure$often from ${units.hour(f.at(start))} to ${units.hour(f.at(end))}."
            }
        }
        val gust = hours.maxOfOrNull { it.gust ?: 0.0 } ?: 0.0
        if (gust >= STORMY) parts += "Gusts up to ${units.speed(gust)}."
        return parts.joinToString(" ")
    }

    fun age(from: Instant, now: Instant): String {
        val minutes = (now.epochSecond - from.epochSecond) / 60
        return "Updated " + when {
            minutes < 2 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 48 * 60 -> "${minutes / 60} h ago"
            else -> "${minutes / 1440} days ago"
        }
    }

    /** "45 min", "1 h", "1 h 15 min", to the nearest five minutes. */
    fun minutes(seconds: Long): String {
        val m = (seconds / 300.0).roundToInt() * 5
        return when { m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" }
    }

    private const val STEP = 900L
}
