package com.l0gic0l.materialradar.wear.glance

import android.text.format.DateFormat
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.Now
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.wear.WatchApp
import java.time.Instant

/** What there is to show on tiles and in complications. They are about the first place in the list. */
internal class Known(val place: Place?, val report: Report?, val prefs: UiPrefs, val units: Units, val now: Instant, /** Whether it is time to fetch it anew. */ val stale: Boolean)

internal fun WatchApp.known(): Known {
    val state = weather.state.value
    val reports = weather.reports.value
    val place = state.pages.firstOrNull()
    val now = clock()
    return Known(place, place?.let { reports[it.id] }, state.prefs, state.prefs.units(resources.configuration.locales[0], DateFormat.is24HourFormat(this)), now, stale(state, reports, now))
}

/** The system does not ask on the dot; a forecast that lacks no more than these seconds to being old is old enough. */
private const val EARLY = 5 * 60

/** The age in seconds at which a forecast is fetched anew for tiles and complications; null if that is not to be done. */
internal fun every(prefs: UiPrefs): Int? = prefs.refreshMinutes.takeIf { it > 0 }?.let { maxOf(it * 60 - EARLY, 10 * 60) }

/** Whether the weather of the first place has to be fetched. */
internal fun stale(state: AppState, reports: Map<String, Report>, now: Instant): Boolean {
    val place = state.pages.firstOrNull() ?: return false
    val forecast = reports[place.id]?.forecast ?: return true
    val age = now.epochSecond - forecast.fetchedAt
    // Fetched in the future: the clock was set back.
    return age < -60 || every(state.prefs).let { it != null && age >= it }
}

/** A time for which a tile or a complication stays as it is. */
internal data class Span(val start: Instant, val end: Instant) {
    /** Stands for the whole of it. */
    val middle: Instant get() = Instant.ofEpochSecond((start.epochSecond + end.epochSecond) / 2)
}

/** The rest of this hour and the hours after it, up to [count] and no further than the forecast goes. */
internal fun Forecast.hoursAhead(t: Instant, count: Int): List<Span> =
    hoursFrom(t).take(count).map { Span(maxOf(t, Instant.ofEpochSecond(it.time)), Instant.ofEpochSecond(it.time + 3600)) }

/** The rest of today and the days after it, from midnight to midnight at the place. */
internal fun Forecast.daysAhead(t: Instant, count: Int): List<Span> = daysFrom(t, count).map(::dateOf).map { date ->
    Span(maxOf(t, date.atStartOfDay(zoneId).toInstant()), date.plusDays(1).atStartOfDay(zoneId).toInstant())
}

/** The hour of the next twelve in which rain or snow is most likely; null if the forecast has no chances. */
internal fun Forecast.wettestAhead(t: Instant): Hour? = hoursFrom(t).takeWhile { it.time < t.epochSecond + 12 * 3600 }.filter { it.chance != null }.maxByOrNull { it.chance!! }

/** The highest and the lowest temperature of the [day], which it has gone beyond if it is so [now]. */
internal fun bounds(now: Now, day: Day): Pair<Double, Double> = maxOf(day.high, now.temp) to minOf(day.low, now.temp)

/** The weather at a moment as it is read out. */
internal fun spoken(place: Place, now: Now, day: Day?, units: Units): String =
    "${place.name}: ${units.temp(now.temp)}, ${Condition.of(now.code).label(now.day)}" + day?.let { bounds(now, it) }?.let { (high, low) -> ", high ${units.temp(high)}, low ${units.temp(low)}" }.orEmpty()
