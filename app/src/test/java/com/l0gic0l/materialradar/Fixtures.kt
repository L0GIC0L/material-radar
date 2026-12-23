package com.l0gic0l.materialradar

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.Now
import com.l0gic0l.materialradar.data.OpenMeteo
import com.l0gic0l.materialradar.data.Step
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Answers recorded from the services on the evening of December 22, 2026, and forecasts made to order. */
object Fixtures {
    fun text(name: String): String = bytes(name).decodeToString()
    fun bytes(name: String): ByteArray = checkNotNull(javaClass.classLoader!!.getResourceAsStream(name)) { name }.use { it.readBytes() }

    /** The moment the forecast was recorded: 7:20 PM in Pittsburgh. */
    val recorded: Instant = Instant.ofEpochSecond(1797985200)
    val pittsburgh: Forecast by lazy { OpenMeteo.parseForecast(text("weather/forecast.json"), recorded) }
    val us = Units.forLocale(Locale.US, false)

    val zone: ZoneId = ZoneId.of("America/New_York")
    val date: LocalDate = LocalDate.of(2026, 6, 10)

    /** [hour] o'clock on June 10, 2026. */
    fun at(hour: Int, minute: Int = 0): Instant = date.atTime(hour, minute).atZone(zone).toInstant()

    private fun hour(time: Long, day: Boolean) = Hour(
        time = time, temp = 20.0, feels = 20.0, humidity = 50, dew = 9.0, chance = 0, rain = 0.0, snow = 0.0, code = 1, pressure = 1015.0,
        cloud = 20, visibility = 20000.0, wind = 2.0, gust = 4.0, windFrom = 270, uv = if (day) 4.0 else 0.0, day = day, cape = 0.0,
    )

    /**
     * Three plain days, June 9 to 11, at 20° with a light west wind; [change] alters any hour, given its
     * hour of the day and how many days after June 10 it is.
     */
    fun forecast(steps: List<Double> = emptyList(), stepsAt: Instant = at(12), change: Hour.(Int, Int) -> Hour = { _, _ -> this }): Forecast {
        val hours = (-1..1).flatMap { d -> (0..23).map { h -> hour(date.plusDays(d.toLong()).atTime(h, 0).atZone(zone).toEpochSecond(), h in 6..20).change(h, d) } }
        val days = (-1..1).map { d ->
            val own = hours.subList((d + 1) * 24, (d + 2) * 24)
            val start = date.plusDays(d.toLong()).atStartOfDay(zone).toEpochSecond()
            Day(
                time = start, code = own.maxOf { it.code }, high = own.maxOf { it.temp }, low = own.minOf { it.temp }, feelsHigh = own.maxOf { it.feels }, feelsLow = own.minOf { it.feels },
                sunrise = start + 5 * 3600 + 50 * 60, sunset = start + 20 * 3600 + 50 * 60, uv = 6.0, rain = own.sumOf { it.rain }, snow = own.sumOf { it.snow },
                rainHours = own.count { it.rain > 0 }.toDouble(), chance = own.maxOf { it.chance ?: 0 }, wind = own.maxOf { it.wind }, gust = own.maxOf { it.gust ?: 0.0 }, windFrom = 270, sunshine = 36000.0,
            )
        }
        val first = hours.first { it.time <= at(12).epochSecond && it.time + 3600 > at(12).epochSecond }
        val now = Now(first.time, first.temp, first.feels, first.humidity, first.dew, first.code, first.day, first.rain, first.cloud, first.pressure, first.visibility, first.wind, first.gust, first.windFrom, first.uv)
        return Forecast(at(12).epochSecond, zone.id, 300.0, now, steps.mapIndexed { i, mm -> Step(stepsAt.epochSecond + i * 900L, mm) }, hours, days)
    }
}
