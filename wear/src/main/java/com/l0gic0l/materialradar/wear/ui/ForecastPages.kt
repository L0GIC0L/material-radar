package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.weather.AlertWords
import com.l0gic0l.materialradar.ui.weather.DayWords
import com.l0gic0l.materialradar.ui.weather.HourWords
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import com.l0gic0l.materialradar.ui.weather.glyphColors
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The weather of [place], as it is known at the moment. */
@Composable
private fun reportOf(app: AppModel, place: String?): Report? = app.weather.reports.collectAsStateWithLifecycle().value[place]

/** Two days, hour by hour. */
@Composable
internal fun HoursPage(app: AppModel, place: String?) {
    val f = reportOf(app, place)?.forecast
    val now = rememberNow(app.clock)
    val hours = remember(f, now.epochSecond / 3600) { f?.hoursFrom(now)?.take(48).orEmpty() }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    ListPage {
        title("Hours")
        if (f == null) { note("There is no forecast at the moment"); return@ListPage }
        item("curve") { DayCurve(f, hours.take(24), shrinking().plain.padding(horizontal = PAD)) }
        for (h in hours) {
            // Each new day starts with its name.
            if (f.at(h.time).hour == 0) f.days.firstOrNull { f.dateOf(it) == f.at(h.time).toLocalDate() }?.let { d -> title(DayWords.name(f, d, now)) }
            item(h.time) {
                val s = shrinking()
                Card({ open = if (open == h.time) null else h.time }, s.box.heightIn(min = 44.dp), transformation = s.surface) { HourRow(f, h, now, open == h.time) }
            }
        }
    }
}

private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.US)

@Composable
private fun HourRow(f: Forecast, h: Hour, now: Instant, open: Boolean) {
    val units = LocalUnits.current
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val at = f.at(h.time)
    val hour = units.hour(at)
    val sky = Condition.of(h.code).label(h.day)
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "${WEEKDAY.format(at)} $hour: $sky, ${units.temp(h.temp)}" }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (h.time <= now.epochSecond) "Now" else hour, Modifier.widthIn(min = 44.dp), style = type.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            WeatherIcon(h.code, h.day, size = 24.dp)
            Text(h.chance?.takeIf { it >= 10 }?.let { "$it%" }.orEmpty(), Modifier.weight(1f).padding(start = 6.dp), style = type.labelMedium, color = glyphColors().rain, maxLines = 1)
            Text(units.temp(h.temp), style = type.titleMedium, fontWeight = FontWeight.Bold, color = scheme.onSurface, maxLines = 1)
        }
        if (open) {
            Text(sky, style = type.titleSmall, color = scheme.onSurface, modifier = Modifier.padding(top = 4.dp))
            Text(HourWords.hour(h, units), style = type.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** Two weeks, each day of which opens. */
@Composable
internal fun DaysPage(app: AppModel, place: String?, ways: Ways) {
    val f = reportOf(app, place)?.forecast
    val now = rememberNow(app.clock)
    val days = remember(f, now.epochSecond / 3600) { f?.daysFrom(now, 14).orEmpty() }
    val whole = app.weather.state.collectAsStateWithLifecycle().value.pages.firstOrNull { it.id == place }
    ListPage {
        if (f == null || whole == null || days.isEmpty()) { title("Days"); note("There is no forecast at the moment"); return@ListPage }
        title("${days.size} days")
        val (from, to) = days.minOf { it.low } to days.maxOf { it.high }
        items(days, { it.time }) { d ->
            val s = shrinking()
            Card({ ways.day(whole, d) }, s.box, transformation = s.surface) { DayRow(f, d, now, from, to) }
        }
    }
}

@Composable
private fun DayRow(f: Forecast, d: Day, now: Instant, from: Double, to: Double) {
    val units = LocalUnits.current
    val type = MaterialTheme.typography
    val name = DayWords.name(f, d, now)
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "$name: ${Condition.of(d.code).label(true)}, from ${units.temp(d.low)} to ${units.temp(d.high)}${d.chance?.takeIf { it >= 10 }?.let { ", $it% chance of rain" }.orEmpty()}" }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = type.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.chance?.takeIf { it >= 10 }?.let { "$it%" }.orEmpty(), Modifier.padding(end = 6.dp), style = type.labelMedium, color = glyphColors().rain, maxLines = 1)
            WeatherIcon(d.code, true, size = 24.dp)
        }
        Range(d.low, d.high, from, to, Modifier.padding(top = 2.dp))
    }
}

/** One day: what it will be like in words, its temperatures through the hours, and its numbers. */
@Composable
internal fun DayPage(app: AppModel, place: String?, time: Long?) {
    val f = reportOf(app, place)?.forecast
    val now = rememberNow(app.clock)
    val units = LocalUnits.current
    val d = f?.days?.firstOrNull { it.time == time }
    ListPage {
        if (f == null || d == null) { title("Day"); note("This day is over"); return@ListPage }
        title(DayWords.name(f, d, now))
        item("sky") {
            Row(shrinking().plain, Arrangement.Center, Alignment.CenterVertically) {
                WeatherIcon(d.code, true, size = 44.dp, moving = true)
                Column(Modifier.padding(start = 10.dp)) {
                    Text("${units.temp(d.high)} / ${units.temp(d.low)}", Modifier.semantics { contentDescription = "High ${units.temp(d.high)}, low ${units.temp(d.low)}" }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(Condition.of(d.code).label(true), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        words(Words.day(f, d, units))
        val hours = f.hoursOf(d)
        if (hours.size > 1) item("curve") { DayCurve(f, hours, shrinking().plain.padding(horizontal = PAD)) }
        facts(factsOf(f, d, units))
    }
}

/** Something to read. */
internal fun TransformingLazyColumnScope.words(text: String, dim: Boolean = false) = item {
    Text(text, shrinking().plain.padding(horizontal = PAD, vertical = GAP), style = MaterialTheme.typography.bodyMedium, color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
}

/** All that is said in a warning. */
@Composable
internal fun WarningPage(app: AppModel, place: String?, key: String?) {
    val report = reportOf(app, place)
    val now = rememberNow(app.clock)
    val a = report?.alerts?.firstOrNull { it.key == key } ?: app.radar.tapped?.alerts?.firstOrNull { it.key == key }
    val units = LocalUnits.current
    ListPage {
        if (a == null) { title("Warning"); note("It has been lifted"); return@ListPage }
        item("title") {
            val colors = warningColors(a)
            Row(shrinking().plain.padding(top = 6.dp), Arrangement.Center) {
                Text(a.event, Modifier.background(colors.containerColor, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }, colors.contentColor, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        words(AlertWords.span(a, now, report?.forecast?.zoneId ?: app.zone, units))
        if (a.area.isNotBlank()) words(a.area, dim = true)
        if (a.instruction.isNotBlank()) words(a.instruction)
        if (a.text.isNotBlank()) words(a.text)
        if (a.sender.isNotBlank()) note(a.sender)
    }
}
