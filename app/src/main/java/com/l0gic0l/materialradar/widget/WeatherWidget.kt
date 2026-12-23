package com.l0gic0l.materialradar.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import com.l0gic0l.materialradar.MainActivity
import com.l0gic0l.materialradar.R
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.weather.DayWords
import com.l0gic0l.materialradar.ui.weather.SkyState
import com.l0gic0l.materialradar.ui.weather.skyPicture
import java.time.Instant
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the widget is about, gathered before it is drawn. */
internal data class Facts(val place: Place?, val report: Report?, val prefs: UiPrefs, val units: Units, val setup: WidgetSetup, val now: Instant) {
    val alert get() = report?.alerts?.firstOrNull { it.activeAt(now) }
}

/** The weather of a place: now, and as many of the next hours and days as fit. */
class WeatherWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val weather = RadarApp.of(context).weather
        val number = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val state by weather.state.collectAsState()
            val reports by weather.reports.collectAsState()
            val setup = state.widgets[number] ?: WidgetSetup()
            val place = state.placeOf(setup)
            val now = remember(state, reports) { Instant.now() }
            WeatherWidgetContent(Facts(place, place?.let { reports[it.id] }, state.prefs, state.prefs.units(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context)), setup, now))
        }
    }
}

class WeatherWidgetReceiver : Receiver() {
    override val glanceAppWidget = WeatherWidget()
}

private val WHITE = ColorProvider(Color.White, Color.White)
private val MARGIN = 8.dp

/** The part of the sky's height, from below, that words leave to the hills. */
private const val HILLS = 0.1f

/** All of a warning's name on one or two [lines] with letters of [size], the longest of which ends [end] dp from the left. */
private class Name(val lines: Int, val size: Float, val end: Float)

/**
 * How the name of a warning fits in a sky [wide] dp across, beside its sign. Null if two lines are too few: its beginning
 * does not tell it from a watch, so then there is only the sign, beside the weather.
 */
private fun Context.name(alert: Alert?, wide: Float): Name? {
    val start = 14 + 14 + 4
    val room = wide - start - 14
    for (lines in 1..2) {
        val size = fitting(alert?.event ?: return null, room, lines) ?: continue
        return Name(lines, size, start + broken(alert.event, size, room).maxOf { width(it, size) })
    }
    return null
}

/** The least height of the sky above the hours and the days: room for the place, how warm it is, and [lines] for the weather or a warning. */
private fun Context.tile(lines: Int) = ((9 + line(14f) * (1 + lines) + line(34f)) / (1 - HILLS)).dp

@Composable
internal fun WeatherWidgetContent(facts: Facts) {
    val context = LocalContext.current
    val size = LocalSize.current
    val inks = inks(facts.prefs)
    val place = facts.place
    val f = facts.report?.forecast
    val open = GlanceModifier.fillMaxSize().ground(inks.of { surfaceContainer }).clickable(actionStartActivity(MainActivity.intent(context, if (place == null) "search" else "weather", place?.id)))
    if (place == null || f == null) {
        Box(open.padding(12.dp), Alignment.Center) { Text(if (place == null) "Tap to add a place" else "${place.name}: no forecast yet", style = words(inks.of { onSurface }, 14f, align = TextAlign.Center)) }
        return
    }
    val low = size.height < 160.dp
    val narrow = size.width < 200.dp
    val inner = innerCorner(context)
    Box(open) {
        when {
            low && narrow -> Tile(facts, place, f, inks, size, outerCorner(context))
            low -> Row(GlanceModifier.fillMaxSize().padding(MARGIN), verticalAlignment = Alignment.CenterVertically) {
                val wide = min(size.width * 0.44f, 160.dp)
                Tile(facts, place, f, inks, DpSize(wide, size.height - MARGIN * 2), inner)
                Hours(facts, f, inks, DpSize(size.width - wide - MARGIN * 2, size.height - MARGIN * 2), GlanceModifier.defaultWeight())
            }
            else -> Column(GlanceModifier.fillMaxSize().padding(MARGIN)) {
                val s = context.letters
                val wide = size.width - MARGIN * 2
                val room = size.height - MARGIN * 2
                // The hours first, at least without their chance of rain, then the days if three of them fit; what is left goes to the sky.
                val sky = context.tile(context.name(facts.alert, wide.value)?.lines ?: 1)
                val least = (30 + context.line(12f) + context.line(14f)).dp
                val hours = if (narrow || room < least + sky) 0.dp else min(least + context.line(11f).dp, room - sky)
                val rest = room - hours - sky
                val days = if (rest >= ROW * s * 3) rest else 0.dp
                Tile(facts, place, f, inks, DpSize(wide, room - hours - days), inner, stamp = !narrow)
                if (hours > 0.dp) Hours(facts, f, inks, DpSize(wide, hours), GlanceModifier.fillMaxWidth().height(hours))
                if (days > 0.dp) Days(facts, f, inks, DpSize(wide, days), narrow, GlanceModifier.fillMaxWidth().height(days))
            }
        }
    }
}

/** Where, how warm and what kind of weather, on a picture of its sky. */
@Composable
private fun Tile(facts: Facts, place: Place, f: Forecast, inks: Inks, size: DpSize, round: Dp, stamp: Boolean = false) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val units = facts.units
    val now = remember(f, facts.now) { f.nowAt(facts.now) }
    val today = f.daysFrom(facts.now, 1).firstOrNull()
    val alert = facts.alert
    val plain = facts.setup.plain
    val ink = if (plain) inks.of { onPrimaryContainer } else WHITE
    val night = context.night
    val span = today?.let { "${units.temp(maxOf(it.high, now.temp))} / ${units.temp(minOf(it.low, now.temp))}" }

    // What fits above the hills, or without them above the edge, from the most to the least important.
    val height = size.height.value - 8
    var room = height - if (plain) 4f else size.height.value * HILLS
    val base = if (room >= context.line(14f) + context.line(34f)) 34f else 28f
    val single = room < context.line(14f) + context.line(base)
    if (!single) room -= context.line(14f) + context.line(base)
    val says = !single && room >= context.line(14f)
    if (says) room -= context.line(14f)
    val name = if (says) context.name(alert, size.width.value)?.takeIf { it.lines < 2 || room >= context.line(14f) } else null
    if (name?.lines == 2) room -= context.line(14f)
    val spans = says && span != null && room >= context.line(13f)
    if (spans) room -= context.line(13f)
    // The last third of the width belongs to the sun and the moon, unless a warning needs it.
    val disc = !single && (name == null || name.end <= size.width.value * 0.66f)
    val large = if (single) listOf(28f, 24f, 20f, 16f).firstOrNull { context.line(it) <= height } ?: 12f
    else listOf(52f, 41f).firstOrNull { context.line(it) <= room + context.line(base) && 16 + context.width(units.temp(now.temp), it) <= size.width.value * 0.7f } ?: base

    val sky = if (plain) null else remember(now, size, round, night, facts.prefs, disc) {
        // A widget is drawn for up to four sizes at once, which share what Android allows. A fifth is left for the rest.
        val fine = sqrt(Widgets.limit(context) / 5 / (4 * size.width.value * size.height.value))
        skyPicture(SkyState.of(now, place.at, f.zoneId, facts.now), if (night) inks.dark else inks.light, night, size, Density(minOf(density, fine)), round, disc = disc).asAndroidBitmap()
    }
    val label = Condition.of(now.code).label(now.day)

    val ground = if (sky != null) GlanceModifier.background(ImageProvider(sky), ContentScale.FillBounds) else GlanceModifier.background(inks.of { primaryContainer }).cornerRadius(round)
    Box(GlanceModifier.size(size.width, size.height).then(ground).semantics { contentDescription = "${place.name}: ${units.temp(now.temp)}, $label" + (span?.let { ", high and low $it" } ?: "") + (alert?.let { ", ${it.event}" } ?: "") }) {
        if (plain && !single && size.width >= 120.dp) {
            val tight = size.width < 170.dp
            Box(GlanceModifier.fillMaxSize().padding(end = 12.dp, bottom = if (tight) 8.dp else 0.dp, top = if (stamp) 36.dp else 0.dp), if (tight) Alignment.BottomEnd else Alignment.CenterEnd) {
                Glyph(now.code, now.day, if (tight) 28.dp else min(56.dp, size.height * 0.5f), facts.prefs, inks, ink)
            }
        }
        Column(GlanceModifier.fillMaxSize().padding(start = 14.dp, end = 10.dp, top = 8.dp)) {
            if (single) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(units.temp(now.temp), style = words(ink, large, bold = true), maxLines = 1)
                    if (alert != null) Sign(alert.event, ink, GlanceModifier.padding(start = 8.dp))
                    Text(place.name, GlanceModifier.padding(start = 8.dp), words(ink, 13f), maxLines = 1)
                }
                return@Column
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (alert != null && !says) Sign(alert.event, ink, GlanceModifier.padding(end = 4.dp))
                Text(place.name, GlanceModifier.defaultWeight(), words(ink, 14f, bold = true), maxLines = 1)
                if (stamp) Stamp(facts, f, ink)
            }
            Text(units.temp(now.temp), style = words(ink, large, bold = true), maxLines = 1)
            if (says) Row(verticalAlignment = Alignment.CenterVertically) {
                if (alert != null) Sign(alert.event.takeIf { name == null }, ink, GlanceModifier.padding(end = 4.dp))
                Text(if (alert != null && name != null) alert.event else label, style = words(ink, name?.size ?: 14f), maxLines = name?.lines ?: 1)
            }
            if (spans) Text(span!!, style = words(ink, 13f), maxLines = 1)
        }
    }
}

/** The sign of a warning. It [says] which one where that is not written beside it. */
@Composable
private fun Sign(says: String?, ink: androidx.glance.unit.ColorProvider, modifier: GlanceModifier) =
    Image(ImageProvider(R.drawable.ic_warning), says, modifier.size(18.dp, 14.dp), colorFilter = ColorFilter.tint(ink))

/** When this was new, and a button for something newer. */
@Composable
private fun Stamp(facts: Facts, f: Forecast, ink: androidx.glance.unit.ColorProvider) {
    val at = Instant.ofEpochSecond(f.fetchedAt)
    val old = facts.now.epochSecond - f.fetchedAt > 12 * 3600
    Row(GlanceModifier.clickable(actionRunCallback<RefreshNow>()).semantics { contentDescription = "${Words.age(at, facts.now)}, tap to refresh" }, verticalAlignment = Alignment.CenterVertically) {
        Text(if (old) Words.age(at, facts.now) else facts.units.time(at.atZone(java.time.ZoneId.systemDefault())), style = words(ink, 12f), maxLines = 1)
        Image(ImageProvider(R.drawable.ic_refresh), null, GlanceModifier.padding(start = 4.dp).size(22.dp, 18.dp), colorFilter = ColorFilter.tint(ink))
    }
}

/** The next hours side by side. */
@Composable
private fun Hours(facts: Facts, f: Forecast, inks: Inks, size: DpSize, modifier: GlanceModifier) {
    val context = LocalContext.current
    val hours = f.hoursFrom(facts.now).drop(1).take((size.width.value / (50 * context.letters)).toInt().coerceIn(1, 9))
    // The chance of rain gives way to the symbol, the symbol to the words, and those shrink if nothing else is left.
    fun words(part: Float) = context.line(12 * part) + context.line(14 * part)
    val fit = listOf(1f, 0.9f, 0.8f, 0.7f, 0.6f).firstOrNull { words(it) <= size.height.value } ?: 0.5f
    val room = size.height.value - words(fit) - 2
    val chances = room >= 26 + context.line(11f) && hours.any { (it.chance ?: 0) >= 20 }
    Row(modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (h in hours) Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(facts.units.hour(f.at(h.time)), style = words(inks.of { onSurfaceVariant }, 12f * fit, align = TextAlign.Center), maxLines = 1)
            if (room >= 14) {
                Spacer(GlanceModifier.height(2.dp))
                Glyph(h.code, h.day, min(26.dp, room.dp), facts.prefs, inks)
            }
            Text(facts.units.temp(h.temp), style = words(inks.of { onSurface }, 14f * fit, bold = true, align = TextAlign.Center), maxLines = 1)
            if (chances) Text((h.chance ?: 0).let { if (it >= 10) "$it%" else "" }, style = words(inks.of { primary }, 11f, align = TextAlign.Center), maxLines = 1)
        }
    }
}

private val ROW = 32.dp

/** The days after this one, each with its range. */
@Composable
private fun Days(facts: Facts, f: Forecast, inks: Inks, size: DpSize, narrow: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val s = context.letters
    val days = f.daysFrom(facts.now, 10).drop(1).take((size.height / (ROW * s)).toInt().coerceIn(1, 9))
    if (days.isEmpty()) return
    val coldest = days.minOf { it.low }
    val warmest = maxOf(days.maxOf { it.high }, coldest + 4)
    val colorful = facts.prefs.icons == IconStyle.COLORFUL
    val names = 44.dp * s
    val chance = 42.dp * s
    val number = 34.dp * s
    val bar = size.width - names - 26.dp - chance - number * 2 - 16.dp - 20.dp
    Column(modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (d in days) Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Text(DayWords.short(f, d, facts.now).first, GlanceModifier.width(names), words(inks.of { onSurface }, 14f, bold = true), maxLines = 1)
            Glyph(d.code, true, 24.dp, facts.prefs, inks)
            if (narrow) {
                Text("${facts.units.temp(d.high)} / ${facts.units.temp(d.low)}", GlanceModifier.defaultWeight(), words(inks.of { onSurface }, 13f, align = TextAlign.End), maxLines = 1)
            } else {
                Text(d.chance?.takeIf { it >= 10 }?.let { "$it%" } ?: "", GlanceModifier.width(chance).padding(start = 4.dp), words(inks.of { primary }, 12f), maxLines = 1)
                Text(facts.units.temp(d.low), GlanceModifier.width(number), words(inks.of { onSurfaceVariant }, 14f, align = TextAlign.End), maxLines = 1)
                if (bar >= 24.dp) {
                    val picture = remember(d, coldest, warmest, bar, colorful) { rangePicture(d.low, d.high, coldest, warmest, bar, density, colorful).asAndroidBitmap() }
                    Box(GlanceModifier.defaultWeight(), Alignment.Center) { Image(ImageProvider(picture), null, GlanceModifier.size(bar, 6.dp), ContentScale.FillBounds, if (colorful) null else ColorFilter.tint(inks.of { primary })) }
                } else {
                    Spacer(GlanceModifier.defaultWeight())
                }
                Text(facts.units.temp(d.high), GlanceModifier.width(number), words(inks.of { onSurface }, 14f, bold = true, align = TextAlign.End), maxLines = 1)
            }
        }
    }
}
