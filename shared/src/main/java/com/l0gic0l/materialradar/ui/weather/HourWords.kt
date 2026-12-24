package com.l0gic0l.materialradar.ui.weather

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.HourMetric
import com.l0gic0l.materialradar.data.Now
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the hourly chart says about itself. */
object HourWords {
    /** The gist of [hours], usually a day of them, for the [metric] on show. */
    fun summary(metric: HourMetric, hours: List<Hour>, units: Units): String {
        if (hours.isEmpty()) return ""
        val span = "in the next ${hours.size} hours"
        return when (metric) {
            HourMetric.TEMPERATURE -> "From ${units.temp(hours.minOf { it.temp })} to ${units.temp(hours.maxOf { it.temp })} $span"
            HourMetric.RAIN -> {
                val chance = hours.maxOf { it.chance ?: 0 }
                val rain = hours.sumOf { it.rain }
                val snow = hours.sumOf { it.snow }
                if (chance < 10 && rain < 0.1) "No rain expected $span"
                else "Up to $chance%" + (if (snow * 1.43 > rain * 0.5 && snow >= 0.1) ", ${units.snow(snow)} of snow" else if (rain >= 0.1) ", ${units.rain(rain)}" else "") + " $span"
            }
            HourMetric.WIND -> "Up to ${units.speed(hours.maxOf { it.wind })}" + (hours.maxOfOrNull { it.gust ?: 0.0 }?.takeIf { it > 0 }?.let { ", gusts to ${units.speed(it)}" } ?: "")
            HourMetric.HUMIDITY -> "From ${hours.minOf { it.humidity }}% to ${hours.maxOf { it.humidity }}% $span"
            HourMetric.UV -> hours.maxOf { it.uv ?: 0.0 }.let { if (it < 0.5) "No sun to speak of" else "Peaks at ${it.roundToInt()}, ${UvLevel.of(it).label.lowercase()}" }
            HourMetric.CLOUD -> hours.map { it.cloud }.average().let { if (it < 12) "Clear skies" else if (it < 38) "Mostly clear skies" else if (it < 68) "Clouds and gaps in turn" else if (it < 88) "Mostly cloudy" else "Overcast" }
            HourMetric.PRESSURE -> {
                val from = hours.first().pressure
                val to = hours.last().pressure
                if (abs(to - from) < 1.5) "Steady at ${units.pressure(from)}" else "${if (to > from) "Rising" else "Falling"} from ${units.pressureNumber(from)} to ${units.pressure(to)}"
            }
        }
    }

    /** Everything else about an hour. */
    fun hour(h: Hour, units: Units): String = listOfNotNull(
        "Feels like ${units.temp(h.feels)}",
        h.chance?.takeIf { it >= 10 }?.let { "$it% chance of ${if (h.snow > 0) "snow" else "rain"}" + if (h.rain >= 0.1) ", ${if (h.snow > 0) units.snow(h.snow) else units.rain(h.rain)}" else "" },
        "wind ${units.speed(h.wind)} ${compass(h.windFrom.toDouble())}", "humidity ${h.humidity}%",
    ).joinToString(", ")
}

object DayWords {
    fun name(f: Forecast, d: Day, now: Instant): String {
        val date = f.dateOf(d)
        return when (val away = ChronoUnit.DAYS.between(now.atZone(f.zoneId).toLocalDate(), date)) {
            0L -> "Today"; 1L -> "Tomorrow"; else -> (if (away in 2..6) LONG else DATED).format(date)
        }
    }

    /** For a narrow column. */
    fun short(f: Forecast, d: Day, now: Instant): Pair<String, String> = f.dateOf(d).let { (if (it == now.atZone(f.zoneId).toLocalDate()) "Today" else WEEKDAY.format(it)) to "${it.dayOfMonth}" }

    private val LONG = DateTimeFormatter.ofPattern("EEEE", Locale.US)
    private val DATED = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.US)
}

/** How it is outside, beyond the bare number. */
object Feel {
    fun reason(n: Now): String {
        val more = n.feels - n.temp
        return when {
            abs(more) < 1.5 -> "Close to the real temperature"
            more > 0 -> if (n.dew >= 16) "The damp air makes it feel warmer" else if (n.day) "The sun makes it feel warmer" else "It feels warmer than it is"
            n.wind >= 2.5 -> "The wind makes it feel colder"
            else -> "The dry air makes it feel colder"
        }
    }

    /** By the dew point, which tells more than the percentage. */
    fun air(dew: Double) = when { dew < 10 -> "Dry"; dew < 16 -> "Comfortable"; dew < 18 -> "A little humid"; dew < 21 -> "Sticky"; else -> "Oppressive" }
    fun sight(meters: Double) = when { meters < 1000 -> "Fog"; meters < 4000 -> "Poor"; meters < 10_000 -> "Hazy"; meters < 20_000 -> "Clear"; else -> "Very clear" }
}

/** Where the pressure went in the last three hours. */
enum class Trend(val label: String) {
    FALLING_FAST("Falling fast"), FALLING("Falling"), STEADY("Steady"), RISING("Rising"), RISING_FAST("Rising fast");

    companion object {
        fun of(f: Forecast, t: Instant): Trend? {
            fun at(time: Long) = f.hours.lastOrNull { it.time <= time && time - it.time < 7200 }?.pressure
            val change = (at(t.epochSecond) ?: return null) - (at(t.epochSecond - 3 * 3600) ?: return null)
            return when { change <= -3.5 -> FALLING_FAST; change <= -1 -> FALLING; change < 1 -> STEADY; change < 3.5 -> RISING; else -> RISING_FAST }
        }
    }
}

/** Where a rate in mm/h stands between nothing and a cloudburst: a third each for light, moderate and heavy rain. */
fun rainLevel(rate: Double): Float = when {
    rate <= 0 -> 0f
    rate < 2.5 -> (rate / 2.5).toFloat() / 3
    rate < 7.6 -> (1 + ((rate - 2.5) / 5.1).toFloat()) / 3
    else -> (2 + ((rate - 7.6) / 22.4).toFloat().coerceAtMost(1f)) / 3
}

/** Slopes for a smooth curve through evenly spaced points that never leaves the range of its neighbors. */
fun tangents(y: FloatArray): FloatArray = FloatArray(y.size) { i ->
    if (y.size < 2) 0f else if (i == 0) y[1] - y[0] else if (i == y.lastIndex) y[i] - y[i - 1] else {
        val a = y[i] - y[i - 1]
        val b = y[i + 1] - y[i]
        if (a * b <= 0) 0f else 2 * a * b / (a + b)
    }
}
