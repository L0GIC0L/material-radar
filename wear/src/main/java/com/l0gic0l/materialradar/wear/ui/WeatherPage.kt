package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme as PhoneTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonDefaults
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.wear.compose.material3.Text
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Status
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.data.zoneOf
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.weather.AlertWords
import com.l0gic0l.materialradar.ui.weather.DayWords
import com.l0gic0l.materialradar.ui.weather.SkyScene
import com.l0gic0l.materialradar.ui.weather.SkyState
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import com.l0gic0l.materialradar.ui.weather.glyphColors
import com.l0gic0l.materialradar.ui.weather.of
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull

/** Lifts white letters off a bright cloud without looking like a shadow. */
private val LIFT = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1.5f), 9f)
private fun TextStyle.lifted() = copy(shadow = LIFT)

/** A forecast this old, in seconds, is not to be mistaken for the present. */
internal const val OLD = 2 * 3600

/** How much of what comes next can be seen below the weather, to say that there is more. */
private val PEEK = 46.dp

/** As many warnings are shown at once; the others open on request. */
private const val FIRST_WARNINGS = 2

/** The weather, a page for each place, side by side. */
@Composable
internal fun WeatherPage(app: AppModel, ways: Ways, locate: () -> Unit, find: () -> Unit) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val reports by app.weather.reports.collectAsStateWithLifecycle()
    val status by app.weather.status.collectAsStateWithLifecycle()
    val now = rememberNow(app.clock)
    val pages = state.pages
    if (pages.isEmpty()) {
        Welcome(app, now, ways, locate, find)
        return
    }
    val chosen = pages.indexOfFirst { it.id == state.current?.id }.coerceAtLeast(0)
    val pager = rememberPagerState(chosen) { pages.size }
    // Tiles and the list of places choose one as well; and a place that is swiped to is the chosen one from then on.
    LaunchedEffect(pages.size, state.current?.id) { if (pager.settledPage != chosen) pager.animateScrollToPage(chosen) }
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage }.filterNotNull().drop(1).collect { i ->
            app.weather.state.value.let { s -> s.pages.getOrNull(i)?.let { if (it.id != s.current?.id) app.weather.select(it.id) } }
        }
    }
    HorizontalPagerScaffold(pager, pageIndicator = if (pages.size > 1) { { HorizontalPageIndicator(pager) } } else null, pageIndicatorAnimationSpec = PagerScaffoldDefaults.FadeOutAnimationSpec) {
        HorizontalPager(pager, Modifier.fillMaxSize(), flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(pager), key = { pages.getOrNull(it)?.id ?: it }) { i ->
            val place = pages.getOrNull(i) ?: return@HorizontalPager
            val near = pager.currentPage == i || pager.targetPage == i
            LaunchedEffect(place, near, state.prefs.model) { if (near) app.refresh(place) }
            AnimatedPage(i, pager) { WeatherOf(app, place, reports[place.id], status[place.id] ?: Status(), now, near, ways) }
        }
    }
}

@Composable
private fun WeatherOf(app: AppModel, place: Place, report: Report?, status: Status, now: Instant, active: Boolean, ways: Ways) {
    val units = LocalUnits.current
    val f = report?.forecast
    val list = rememberTransformingLazyColumnState()
    val high = LocalConfiguration.current.screenHeightDp.dp - PEEK
    val alerts = report?.alerts.orEmpty().filter { it.activeAt(now) }
    val rain = remember(f, now, units) { f?.let { Words.rainAhead(it, now, units) } }
    var allWarnings by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        SkyBehind(place, f, now, active, list, high)
        ListPage(
            list, top = 0.dp,
            end = {
                EdgeButton({ app.refresh(place, force = true) }, buttonSize = EdgeButtonSize.Small, enabled = !status.loading, colors = ButtonDefaults.filledTonalButtonColors()) {
                    if (status.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Refresh, "Update now", Modifier.size(EdgeButtonDefaults.iconSizeFor(EdgeButtonSize.Small)))
                }
            },
        ) {
            item("now") { Hero(place, f, status, now, high) }
            if (f == null && status.problem != null) button("Try again", icon = Icons.Rounded.Refresh, enabled = !status.loading) { app.refresh(place, force = true) }
            val warnings = if (allWarnings || alerts.size <= FIRST_WARNINGS + 1) alerts else alerts.take(FIRST_WARNINGS)
            for (a in warnings) warning(a, now, f, app, units) { ways.warning(place, a) }
            if (warnings.size < alerts.size) button("${alerts.size - warnings.size} more warnings", key = "more") { allWarnings = true }
            button("Radar", rain?.title, Icons.Rounded.Radar, colors = { ButtonDefaults.buttonColors() }) { app.radar.go(place); ways.radar() }
            if (f == null) return@ListPage
            if (rain?.dry == false) item("rain") {
                val steps = remember(f, now) { f.steps.filter { it.time + 900 > now.epochSecond } }
                RainBars(f, steps, "Rain by the quarter of an hour. ${rain.title}", shrinking().plain.padding(horizontal = PAD, vertical = GAP))
            }
            item("hours") {
                val s = shrinking()
                Card({ ways.hours(place) }, s.box, transformation = s.surface) { NextHours(f, now) }
            }
            item("days") {
                val s = shrinking()
                Card({ ways.days(place) }, s.box, transformation = s.surface) { NextDays(f, now) }
            }
            title("Right now")
            facts(factsNow(f, report, place, now, units))
            note(Words.age(Instant.ofEpochSecond(f.fetchedAt), now))
            button("Places", icon = Icons.Rounded.Place, onClick = ways::places)
            button("Settings", icon = Icons.Rounded.Settings, onClick = ways::settings)
        }
    }
}

/** The sky over the place, behind everything. It fades into black as the list is scrolled over it. */
@Composable
private fun SkyBehind(place: Place, f: Forecast?, now: Instant, active: Boolean, list: TransformingLazyColumnState, high: Dp) {
    val minute = now.epochSecond / 60
    val sky = remember(f, place.at, minute) {
        f?.nowAt(now)?.let { SkyState.of(it, place.at, f.zoneId, now) } ?: SunMoon.sunPosition(now, place.at.lat, place.at.lon).let { SkyState(Condition(Sky.MOSTLY_CLEAR), 20, it.altitude, 0.5f, 0.5f, false, 3f) }
    }
    val room = with(LocalDensity.current) { high.toPx() } * 0.85f
    fun left(): Float = list.layoutInfo.visibleItems.let { v -> if (v.isEmpty()) 1f else v.firstOrNull { it.index == 0 }?.let { (1 + it.offset / room).coerceIn(0f, 1f) } ?: 0f }
    val seen by remember(list) { derivedStateOf { left() > 0f } }
    if (seen) SkyScene(sky, Modifier.fillMaxSize().graphicsLayer { alpha = left() }, active, open = false, round = true)
}

/** The weather in large letters. */
@Composable
private fun Hero(place: Place, f: Forecast?, status: Status, now: Instant, high: Dp) {
    val units = LocalUnits.current
    val type = MaterialTheme.typography
    val wide = LocalConfiguration.current.screenWidthDp.dp
    val at = remember(f, now.epochSecond / 60) { f?.nowAt(now) }
    Fitting(Modifier.fillMaxWidth().height(high).padding(top = (high + PEEK) * 0.13f)) {
        Row(Modifier.widthIn(max = wide * 0.66f), verticalAlignment = Alignment.CenterVertically) {
            if (place.isHere) Icon(Icons.Rounded.NearMe, "Your location", Modifier.padding(end = 3.dp).size(13.dp), tint = Color.White)
            Text(place.name, style = type.titleMedium.lifted(), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        }
        if (f == null || at == null) {
            Column(Modifier.padding(start = PAD, end = PAD, top = high * 0.15f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (status.problem == null || status.loading) CircularProgressIndicator(Modifier.size(36.dp))
                Text(status.problem?.label ?: "Loading the forecast", style = type.bodyMedium.lifted(), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
            return@Fitting
        }
        val size = with(LocalDensity.current) { ((high + PEEK) * 0.29f).toSp() }
        Text(units.temp(at.temp), Modifier.digits(), Color.White, style = type.numeralLarge.lifted().copy(fontSize = size, lineHeight = size, fontWeight = FontWeight(LocalPrefs.current.numbers.weight)))
        Text(Condition.of(at.code).label(at.day), style = type.titleMedium.lifted(), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val small = type.bodySmall.lifted()
        // On a small watch there is room for one more line only, and an old forecast has to say so.
        if (status.problem != null || now.epochSecond - f.fetchedAt > OLD) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudOff, null, Modifier.size(12.dp), tint = Color.White)
            Text(Words.age(Instant.ofEpochSecond(f.fetchedAt), now), style = small, color = Color.White, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
        } else f.daysFrom(now, 1).firstOrNull()?.let { d ->
            Row(Modifier.padding(top = 1.dp), Arrangement.spacedBy(10.dp)) {
                Bound("↑", "High", units.temp(maxOf(d.high, at.temp)))
                Bound("↓", "Low", units.temp(minOf(d.low, at.temp)))
            }
        }
        Text("Feels like ${units.temp(at.feels)}", style = small, color = Color.White, maxLines = 1)
    }
}

/** Without most of the room a line keeps above and below its digits for the strokes of letters. */
private fun Modifier.digits() = layout { text, room ->
    val line = text.measure(room)
    val spare = line.height / 9
    layout(line.width, line.height - 2 * spare) { line.place(0, -spare) }
}

/** One below the other, as long as there is room for the whole of them. */
@Composable
private fun Fitting(modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { all, room ->
    var high = 0
    val fitting = all.map { it.measure(Constraints(maxWidth = room.maxWidth)) }.takeWhile { high += it.height; high <= room.maxHeight }
    layout(room.maxWidth, room.maxHeight) {
        var y = 0
        for (line in fitting) { line.place((room.maxWidth - line.width) / 2, y); y += line.height }
    }
}

@Composable
private fun Bound(arrow: String, name: String, value: String) =
    Text("$arrow$value", Modifier.clearAndSetSemantics { contentDescription = "$name $value" }, style = MaterialTheme.typography.titleSmall.lifted(), color = Color.White)

private fun TransformingLazyColumnScope.warning(a: Alert, now: Instant, f: Forecast?, app: AppModel, units: Units, open: () -> Unit) =
    button(a.event, AlertWords.span(a, now, f?.zoneId ?: app.zone, units), Icons.Rounded.Warning, "warning ${a.key}", colors = { warningColors(a) }, onClick = open)

@Composable
internal fun warningColors(a: Alert) = PhoneTheme.colorScheme.of(a.severity).let { (ground, ink) -> ButtonDefaults.filledTonalButtonColors(ground, ink, ink.copy(alpha = 0.85f), ink) }

/** The next few hours, side by side. */
@Composable
private fun NextHours(f: Forecast, now: Instant) {
    val units = LocalUnits.current
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    // As many as there is room for in the card, whatever the size of the watch and its letters.
    val count = ((LocalConfiguration.current.screenWidthDp * 0.9f - 24) / (36 * LocalDensity.current.fontScale)).roundToInt()
    val hours = remember(f, now, count) { f.hoursFrom(now).drop(1).take(count) }
    Text("Next hours", style = type.titleSmall, color = scheme.primary, modifier = Modifier.semantics { heading() })
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
        for (h in hours) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(units.hour(f.at(h.time)).replace(" ", ""), style = type.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
            WeatherIcon(h.code, h.day, Modifier.padding(vertical = 1.dp), 24.dp)
            Text(units.temp(h.temp), style = type.labelMedium, fontWeight = FontWeight.Bold, color = scheme.onSurface, maxLines = 1)
            if (hours.any { (it.chance ?: 0) >= 10 }) Text(h.chance?.takeIf { it >= 10 }?.let { "$it%" }.orEmpty(), style = type.labelSmall, color = glyphColors().rain, maxLines = 1)
        }
    }
}

/** The next few days, one below the other. */
@Composable
private fun NextDays(f: Forecast, now: Instant) {
    val type = MaterialTheme.typography
    val days = remember(f, now) { f.daysFrom(now, 14) }
    Text("Next days", style = type.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
    val (from, to) = days.minOf { it.low } to days.maxOf { it.high }
    for (d in days.take(5)) Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(DayWords.short(f, d, now).first, Modifier.widthIn(min = 44.dp), style = type.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        WeatherIcon(d.code, true, Modifier.padding(horizontal = 4.dp), 20.dp)
        Range(d.low, d.high, from, to, Modifier.weight(1f))
    }
}

/** What is shown as long as there is no place. */
@Composable
private fun Welcome(app: AppModel, now: Instant, ways: Ways, locate: () -> Unit, find: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val high = LocalConfiguration.current.screenHeightDp.dp
    Box(Modifier.fillMaxSize()) {
        val somewhere = remember { Place("", "", at = LatLon(39.0, app.zone.rules.getOffset(now).totalSeconds / 240.0), zone = app.zone.id) }
        SkyBehind(somewhere, null, now, true, list, high)
        ListPage(list) {
            title("Where are you?")
            button(if (app.locating) "Looking for you" else "Use my location", icon = Icons.Rounded.NearMe, key = "here", colors = { ButtonDefaults.buttonColors() }, enabled = !app.locating, onClick = locate)
            button("Find a place", icon = Icons.Rounded.Search, onClick = find)
            button("Radar", icon = Icons.Rounded.Radar, onClick = ways::radar)
            button("Settings", icon = Icons.Rounded.Settings, onClick = ways::settings)
        }
    }
}
