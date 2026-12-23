package com.l0gic0l.materialradar.work

import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Severity
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.weather.AlertWords
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/** The kinds of notifications, as the phone's own settings list them. */
enum class Channel(val label: String, val about: String) {
    EXTREME("Extreme warnings", "Danger to life, such as a tornado close by"),
    WARNING("Weather warnings", "All other warnings of the Weather Service"),
    RAIN("Rain soon", "When rain or snow is about to reach your first place"),
    BRIEFING("Daily briefing", "The weather of the day in two sentences"),
}

/** A notification to be. */
data class Notice(
    val channel: Channel,
    /** The same for the one it takes the place of. */
    val tag: String,
    val title: String,
    val text: String,
    /** To read once it is opened up. */
    val more: String = text,
    /** The id of the place to show on a tap. */
    val place: String,
    /** It may be seen, but not heard. */
    val quiet: Boolean = false,
    /** When it goes by itself, in Unix seconds. */
    val until: Long,
    /** The weather to picture, if it is about any. */
    val code: Int? = null,
)

@Serializable
data class Told(val severity: Severity, val until: Long)

/** What was told already. */
@Serializable
data class Sent(
    /** By place and warning. */
    val warnings: Map<String, Told> = emptyMap(),
    /** When the rain that was told last was to start. */
    val rain: Long = 0,
    /** The date of the last briefing. */
    val briefing: String = "",
)

/** What is to be told now, which warnings are [over], and what is to be remembered. */
data class Due(val notices: List<Notice>, val over: Set<String>, val sent: Sent)

/** Decides what is worth a notification: only what was asked for, and nothing twice. */
object Notices {
    private const val HOUR = 3600L

    /** Rain is told an hour ahead at most, and the next rain only if it comes this much later. */
    private const val RAIN_AHEAD = HOUR
    private const val RAIN_APART = 2 * HOUR

    /** Minutes after which a briefing that could not be sent in time is left out. */
    private const val LATE = 4 * 60

    /** From this hour on, the briefing is about the next day. */
    private const val EVENING = 17

    /** [now] is the time of the phone, which its quiet hours and the briefing go by. */
    fun due(state: AppState, reports: Map<String, Report>, sent: Sent, now: ZonedDateTime, units: Units): Due {
        val prefs = state.prefs
        val quiet = isQuiet(prefs, now)
        val warnings = warnings(state.pages, reports, prefs, sent, now, units, quiet)
        val first = state.pages.firstOrNull()
        val f = first?.let { reports[it.id]?.forecast }?.takeIf { now.toEpochSecond() - it.fetchedAt < 2 * HOUR }
        val rain = if (f != null && prefs.rainSoon && !quiet) rain(first, f, sent, now, units) else null
        val today = now.toLocalDate().toString()
        val late = now.hour * 60 + now.minute - prefs.briefingAt
        val briefing = if (f != null && prefs.briefing && sent.briefing != today && late in 0 until LATE) briefing(first, f, reports[first.id]?.alerts.orEmpty(), now, units, quiet) else null
        return Due(
            warnings.notices + listOfNotNull(rain?.first, briefing), warnings.over,
            warnings.sent.copy(rain = rain?.second ?: sent.rain, briefing = if (briefing != null) today else sent.briefing),
        )
    }

    fun isQuiet(prefs: UiPrefs, now: ZonedDateTime): Boolean {
        val m = now.hour * 60 + now.minute
        val (from, to) = prefs.quietFrom to prefs.quietTo
        // From ten to seven goes over midnight.
        return prefs.quiet && if (from <= to) m in from until to else m >= from || m < to
    }

    private fun warnings(places: List<Place>, reports: Map<String, Report>, prefs: UiPrefs, sent: Sent, now: ZonedDateTime, units: Units, quiet: Boolean): Due {
        val t = now.toEpochSecond()
        val active = places.flatMap { p -> reports[p.id]?.alerts.orEmpty().filter { it.until > t }.map { p to it } }
        val keys = active.map { (_, a) -> a.key }.toSet()
        val told = sent.warnings.filter { (id, w) -> active.any { (p, a) -> id == id(p, a) } || w.until <= t && w.until + HOUR > t }.toMutableMap()
        val over = sent.warnings.keys.map { it.substringAfter(' ') }.filter { it !in keys }.toSet() - told.keys.map { it.substringAfter(' ') }.toSet()
        val notices = active.filter { (_, a) -> wanted(prefs.alertLevel, a.severity) }.groupBy { (_, a) -> a.key }.values.sortedWith(compareBy(Alert.WORST_FIRST) { it.first().second }).mapNotNull { same ->
            val new = same.filter { (p, a) -> told[id(p, a)].let { it == null || a.severity < it.severity } }
            for ((p, a) in same) told[id(p, a)] = Told(minOf(a.severity, told[id(p, a)]?.severity ?: a.severity), a.until)
            val (place, a) = new.firstOrNull() ?: return@mapNotNull null
            Notice(
                if (a.severity == Severity.EXTREME) Channel.EXTREME else Channel.WARNING, tag(a.key), a.event, "${names(same.map { it.first.name })}, ${span(a, reports[place.id]?.forecast, now, units)}",
                listOf(a.instruction, a.text).filter { it.isNotBlank() }.joinToString("\n\n"), place.id, quiet && a.severity != Severity.EXTREME, a.until,
            )
        }
        return Due(notices, over.map(::tag).toSet(), sent.copy(warnings = told))
    }

    private fun id(p: Place, a: Alert) = "${p.id} ${a.key}"
    private fun tag(key: String) = "warning $key"

    private fun wanted(level: AlertLevel, s: Severity) = when (level) { AlertLevel.OFF -> false; AlertLevel.EXTREME -> s == Severity.EXTREME; AlertLevel.SEVERE -> s <= Severity.SEVERE; AlertLevel.ALL -> true }

    private fun span(a: Alert, f: Forecast?, now: ZonedDateTime, units: Units) = AlertWords.span(a, now.toInstant(), f?.zoneId ?: now.zone, units).replaceFirstChar { it.lowercase() }

    private fun names(all: List<String>): String = all.distinct().let { n -> if (n.size > 3) "${n[0]}, ${n[1]} and ${n.size - 2} more" else if (n.size > 1) "${n.dropLast(1).joinToString(", ")} and ${n.last()}" else n.single() }

    /** The notice, and when the rain starts. */
    private fun rain(place: Place, f: Forecast, sent: Sent, now: ZonedDateTime, units: Units): Pair<Notice, Long>? {
        val rain = Words.rainAhead(f, now.toInstant(), units) ?: return null
        val wait = rain.until?.takeIf { !rain.falling && it <= RAIN_AHEAD } ?: return null
        val start = now.toEpochSecond() + wait
        if (start - sent.rain < RAIN_APART) return null
        return Notice(Channel.RAIN, "rain", rain.title, place.name, place = place.id, until = start + HOUR / 4, code = if (rain.snow) 73 else 63) to start
    }

    /** The day in a few words. */
    fun briefing(place: Place, f: Forecast, alerts: List<Alert>, now: ZonedDateTime, units: Units, quiet: Boolean = false): Notice? {
        val ahead = if (now.hour >= EVENING) 1 else 0
        val day = f.daysFrom(now.toInstant(), 2).getOrNull(ahead) ?: return null
        val text = Words.day(f, day, units)
        val warnings = alerts.filter { it.activeAt(now.toInstant()) }.map { "${it.event}, ${span(it, f, now, units)}" }
        return Notice(
            Channel.BRIEFING, "briefing", "${place.name} ${if (ahead == 1) "tomorrow" else "today"}: ${units.temp(day.high)} / ${units.temp(day.low)}", text,
            (listOf(text) + warnings).joinToString("\n"), place.id, quiet, now.toEpochSecond() + 12 * HOUR, day.code,
        )
    }
}
