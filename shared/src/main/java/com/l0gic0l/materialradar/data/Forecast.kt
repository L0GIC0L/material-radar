package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.LatLon
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/*
 * The weather at one place, in °C, m/s, hPa, mm (snow in cm) and meters. Times are Unix seconds.
 * A value the forecast model does not have is null.
 */

/** A saved place, or the one the phone is at. */
@Serializable
data class Place(
    val id: String,
    val name: String,
    /** State and country, for telling two Portlands apart. */
    val region: String = "",
    val at: LatLon,
    /** Two letters, when known. */
    val country: String = "",
    val zone: String = "",
) {
    val isHere get() = id == HERE

    companion object {
        /** The id of the place that follows the phone. */
        const val HERE = "here"
    }
}

/** The weather at a moment. */
@Serializable
data class Now(
    val time: Long,
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val dew: Double,
    val code: Int,
    val day: Boolean,
    val rain: Double,
    val cloud: Int,
    val pressure: Double,
    val visibility: Double?,
    val wind: Double,
    val gust: Double?,
    /** Where the wind comes from, in degrees. */
    val windFrom: Int,
    val uv: Double?,
)

/** A quarter of an hour, for rain in the near future: [rain] includes the melted [snow] (cm). */
@Serializable
data class Step(val time: Long, val rain: Double, val snow: Double = 0.0)

@Serializable
data class Hour(
    val time: Long,
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val dew: Double,
    /** Of any rain or snow, in percent. */
    val chance: Int?,
    val rain: Double,
    val snow: Double,
    val code: Int,
    val pressure: Double,
    val cloud: Int,
    val visibility: Double?,
    val wind: Double,
    val gust: Double?,
    val windFrom: Int,
    val uv: Double?,
    val day: Boolean,
    /** Energy for thunderstorms, in J/kg. */
    val cape: Double?,
)

@Serializable
data class Day(
    /** Midnight at the place. */
    val time: Long,
    val code: Int,
    val high: Double,
    val low: Double,
    val feelsHigh: Double,
    val feelsLow: Double,
    /** 0 when the sun does not rise or set that day. */
    val sunrise: Long,
    val sunset: Long,
    val uv: Double?,
    val rain: Double,
    val snow: Double,
    val rainHours: Double,
    val chance: Int?,
    val wind: Double,
    val gust: Double?,
    val windFrom: Int,
    /** Seconds of sunshine. */
    val sunshine: Double?,
)

@Serializable
data class Forecast(
    val fetchedAt: Long,
    val zone: String,
    val elevation: Double,
    val now: Now,
    val steps: List<Step>,
    /** From yesterday's midnight on. */
    val hours: List<Hour>,
    /** From yesterday on. */
    val days: List<Day>,
) {
    val zoneId: ZoneId get() = zoneOf(zone)

    fun at(time: Long): ZonedDateTime = Instant.ofEpochSecond(time).atZone(zoneId)

    fun dateOf(day: Day): LocalDate = at(day.time + 12 * 3600).toLocalDate()

    /** The hour in progress and those after it. */
    fun hoursFrom(t: Instant): List<Hour> = hours.dropWhile { it.time + 3600 <= t.epochSecond }

    /** Today, as the place sees it, and the days after. */
    fun daysFrom(t: Instant, count: Int): List<Day> = t.atZone(zoneId).toLocalDate().let { today -> days.dropWhile { dateOf(it) < today }.take(count) }

    fun hoursOf(day: Day): List<Hour> = dateOf(day).let { date -> hours.filter { at(it.time).toLocalDate() == date } }

    fun aDayBefore(t: Instant): Hour? = (t.epochSecond - 86400).let { then -> hours.firstOrNull { it.time <= then && it.time + 3600 > then } }

    /** The measured weather while it is fresh, then what the forecast says for the moment. */
    fun nowAt(t: Instant): Now {
        val s = t.epochSecond
        if (s - now.time < FRESH || hours.isEmpty()) return now
        val i = hours.indexOfLast { it.time <= s }.coerceAtLeast(0)
        val a = hours[i]
        val b = hours.getOrElse(i + 1) { a }
        val f = ((s - a.time) / 3600.0).coerceIn(0.0, 1.0)
        fun mix(from: Double, to: Double) = from + (to - from) * f
        return Now(
            time = s, temp = mix(a.temp, b.temp), feels = mix(a.feels, b.feels), humidity = mix(a.humidity.toDouble(), b.humidity.toDouble()).toInt(), dew = mix(a.dew, b.dew),
            code = a.code, day = a.day, rain = a.rain, cloud = a.cloud, pressure = mix(a.pressure, b.pressure), visibility = a.visibility, wind = mix(a.wind, b.wind),
            gust = a.gust, windFrom = a.windFrom, uv = a.uv,
        )
    }

    companion object {
        /** Seconds a measurement counts as "now". */
        private const val FRESH = 45 * 60
    }
}

/** An unknown zone, from a newer time zone table than the phone's, must not take the page down. */
fun zoneOf(name: String): ZoneId = runCatching { ZoneId.of(name) }.getOrElse { ZoneId.systemDefault() }

@Serializable
data class AirHour(val time: Long, val us: Int?, val eu: Int?)

@Serializable
data class Pollen(val name: String, /** Grains per cubic meter. */ val grains: Double) {
    val level get() = when { grains < 1 -> "None"; grains < 20 -> "Low"; grains < 50 -> "Moderate"; grains < 200 -> "High"; else -> "Very high" }
}

/** Air quality; the amounts are in µg/m³. */
@Serializable
data class Air(
    val time: Long,
    val us: Int?,
    val eu: Int?,
    val pm25: Double?,
    val pm10: Double?,
    val ozone: Double?,
    val no2: Double?,
    val so2: Double?,
    val co: Double?,
    val hours: List<AirHour> = emptyList(),
    val pollen: List<Pollen> = emptyList(),
) {
    /** How good the air is on the scale people know in [country]. */
    fun index(country: String): AirIndex? = if (country in EUROPE && eu != null) AirIndex(eu, AirLevel.eu(eu), true) else us?.let { AirIndex(it, AirLevel.us(it), false) }

    private companion object {
        /** Countries that use the European index. */
        val EUROPE = setOf("AT", "BE", "BG", "CH", "CY", "CZ", "DE", "DK", "EE", "ES", "FI", "FR", "GB", "GR", "HR", "HU", "IE", "IS", "IT", "LI", "LT", "LU", "LV", "MT", "NL", "NO", "PL", "PT", "RO", "SE", "SI", "SK")
    }
}

data class AirIndex(val number: Int, val level: AirLevel, val european: Boolean)

/** The steps of the official scales, from the best to the worst. */
enum class AirLevel(val label: String, val advice: String) {
    GOOD("Good", "A good time to be outside."),
    FAIR("Fair", "Fine for nearly everyone."),
    MODERATE("Moderate", "Unusually sensitive people may want to take it easier."),
    SENSITIVE("Unhealthy for sensitive groups", "Children, older people and anyone with asthma should take it easier outside."),
    POOR("Poor", "Cut down on long, hard exercise outside."),
    UNHEALTHY("Unhealthy", "Everyone should cut down on long, hard exercise outside."),
    VERY_UNHEALTHY("Very unhealthy", "Stay inside if you can."),
    HAZARDOUS("Hazardous", "Stay inside with the windows shut.");

    companion object {
        fun us(aqi: Int) = when { aqi <= 50 -> GOOD; aqi <= 100 -> MODERATE; aqi <= 150 -> SENSITIVE; aqi <= 200 -> UNHEALTHY; aqi <= 300 -> VERY_UNHEALTHY; else -> HAZARDOUS }
        fun eu(aqi: Int) = when { aqi <= 20 -> GOOD; aqi <= 40 -> FAIR; aqi <= 60 -> MODERATE; aqi <= 80 -> POOR; aqi <= 100 -> VERY_UNHEALTHY; else -> HAZARDOUS }
    }
}

/** What several weather models say about the same days. */
@Serializable
data class ModelRuns(val days: List<Long>, val runs: List<ModelRun>)

@Serializable
data class ModelRun(val model: ForecastModel, val highs: List<Double?>, val lows: List<Double?>, val rain: List<Double?>)
