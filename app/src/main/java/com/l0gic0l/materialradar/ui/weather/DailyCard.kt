package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.expressive.overMargin
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant
import kotlin.math.roundToInt

/** From this day on a forecast is little more than a trend. */
private const val TREND = 9

/** Two weeks as a list: each day with its range between the coldest and the warmest of them all. A tap opens the day. */
@Composable
internal fun DailyCard(f: Forecast, now: Instant, count: Int, modifier: Modifier = Modifier) {
    val days = remember(f, now.epochSecond / 3600, count) { f.daysFrom(now, count) }
    if (days.isEmpty()) return
    val low = days.minOf { it.low }
    val high = maxOf(days.maxOf { it.high }, low + 4)
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    val grow = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val moving = decorativeMotion()
    LaunchedEffect(Unit) { if (moving) grow.animateTo(1f, spec) else grow.snapTo(1f) }
    WeatherCard(if (days.size >= 14) "Two weeks" else "${days.size} days", Icons.Rounded.CalendarMonth, modifier) {
        Column(Modifier.padding(top = 6.dp).overMargin(8.dp)) {
            days.forEachIndexed { i, d ->
                if (i == TREND) Text(
                    "Further ahead this is a trend more than a forecast", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 4.dp),
                )
                DayRow(f, d, now, i == 0, low, high, d.time == open, { grow.value }) { open = if (open == d.time) null else d.time }
            }
        }
    }
}

@Composable
private fun DayRow(f: Forecast, d: Day, now: Instant, today: Boolean, low: Double, high: Double, open: Boolean, grow: () -> Float, onClick: () -> Unit) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val glyphs = glyphColors()
    val heat = heatColors()
    val tick = rememberTick()
    val turn by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "turn")
    val (name, number) = DayWords.short(f, d, now)
    val chance = d.chance?.takeIf { it >= 10 }
    val snow = d.snow > 0 && d.snow * 1.43 > d.rain * 0.5
    val says = "${DayWords.name(f, d, now)}: ${Condition.of(d.code).label(true)}, high ${units.temp(d.high)}, low ${units.temp(d.low)}" + (chance?.let { ", $it% chance of ${if (snow) "snow" else "rain"}" } ?: "")
    Surface(shape = corner(18.dp), color = if (open) scheme.surfaceContainerHighest.copy(alpha = 0.6f) else Color.Transparent) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(corner(18.dp)).clickable(remember { MutableInteractionSource() }, ripple(), onClickLabel = if (open) "Close" else "More about this day") { tick(); onClick() }
                    .semantics(mergeDescendants = true) { contentDescription = says; stateDescription = if (open) "Open" else "" }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.width(66.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = if (today) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                    if (!today) Text(number, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
                }
                WeatherIcon(d.code, true, size = 28.dp, named = false)
                Text(chance?.let { "$it%" } ?: "", style = MaterialTheme.typography.labelLarge, color = if (glyphs.line) scheme.primary else if (snow) glyphs.snow else glyphs.rain, modifier = Modifier.padding(start = 6.dp).width(42.dp), maxLines = 1)
                Text(units.temp(d.low), style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 32.dp))
                val nowTemp = if (today) f.nowAt(now).temp else null
                Canvas(Modifier.weight(1f).padding(horizontal = 10.dp).height(14.dp)) {
                    val y = size.height / 2
                    val thick = 6.dp.toPx()
                    drawRoundRect(scheme.surfaceContainerHighest, Offset(0f, y - thick / 2), Size(size.width, thick), CornerRadius(thick / 2))
                    fun x(t: Double) = ((t - low) / (high - low)).toFloat() * (size.width - thick) + thick / 2
                    val middle = (x(d.low) + x(d.high)) / 2
                    val half = (x(d.high) - x(d.low)) / 2 * grow() + thick / 2
                    drawRoundRect(
                        Brush.horizontalGradient((0..4).map { k -> heat.of(d.low + (d.high - d.low) * k / 4, ((d.low + (d.high - d.low) * k / 4 - low) / (high - low)).toFloat()) }, x(d.low), x(d.high).coerceAtLeast(x(d.low) + 1)),
                        Offset(middle - half, y - thick / 2), Size(half * 2, thick), CornerRadius(thick / 2),
                    )
                    if (nowTemp != null) {
                        val at = x(nowTemp.coerceIn(low, high))
                        drawCircle(scheme.surfaceContainer, 6.5.dp.toPx(), Offset(at, y))
                        drawCircle(scheme.onSurface, 4.dp.toPx(), Offset(at, y))
                    }
                }
                Text(units.temp(d.high), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 32.dp))
                Icon(Icons.Rounded.ExpandMore, null, Modifier.padding(start = 4.dp).size(20.dp).rotate(turn), tint = scheme.onSurfaceVariant)
            }
            AnimatedVisibility(open) { DayDetails(f, d) }
        }
    }
}

/** A day opened up: a sentence, every third hour, and the numbers. */
@Composable
private fun DayDetails(f: Forecast, d: Day) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val glyphs = glyphColors()
    val hours = remember(f, d) { f.hoursOf(d).filter { f.at(it.time).hour % 3 == 0 } }
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 14.dp)) {
        Text(remember(f, d, units) { Words.day(f, d, units) }, style = MaterialTheme.typography.bodyMedium)
        if (hours.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            for (h in hours) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(units.hour(f.at(h.time)), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                WeatherIcon(h.code, h.day, size = 24.dp)
                Text(units.temp(h.temp), style = MaterialTheme.typography.titleSmall)
                Text(h.chance?.takeIf { it >= 10 }?.let { "$it%" } ?: "", style = MaterialTheme.typography.labelSmall, color = if (glyphs.line) scheme.primary else glyphs.rain)
            }
        }
        val facts = buildList {
            if (d.snow >= 0.1) add("Snow" to units.snow(d.snow))
            if (d.rain >= 0.1) add((if (d.snow >= 0.1) "Melted" else "Rain") to units.rain(d.rain))
            add("Wind" to "${units.speed(d.wind)} ${compass(d.windFrom.toDouble())}")
            d.gust?.let { add("Gusts" to units.speed(it)) }
            add("Feels like" to "${units.temp(d.feelsLow)} to ${units.temp(d.feelsHigh)}")
            d.uv?.let { add("UV index" to "${it.roundToInt()}, ${UvLevel.of(it).label.lowercase()}") }
            d.sunshine?.let { add("Sunshine" to "${(it / 3600).roundToInt()} h") }
            if (d.sunrise > 0 && d.sunset > 0) { add("Sunrise" to units.time(f.at(d.sunrise))); add("Sunset" to units.time(f.at(d.sunset))) }
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in facts.chunked(3)) Row(Modifier.fillMaxWidth()) {
                for ((label, value) in row) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
                repeat(3 - row.size) { Column(Modifier.weight(1f)) {} }
            }
        }
    }
}
