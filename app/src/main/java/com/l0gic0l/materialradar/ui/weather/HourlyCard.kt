@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.HourMetric
import com.l0gic0l.materialradar.ui.expressive.overMargin
import com.l0gic0l.materialradar.ui.motion.Glide
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal val HourMetric.icon: ImageVector
    get() = when (this) {
        HourMetric.TEMPERATURE -> Icons.Rounded.Thermostat; HourMetric.RAIN -> Icons.Rounded.Umbrella; HourMetric.WIND -> Icons.Rounded.Air; HourMetric.HUMIDITY -> Icons.Rounded.Opacity
        HourMetric.UV -> Icons.Rounded.WbSunny; HourMetric.CLOUD -> Icons.Rounded.Cloud; HourMetric.PRESSURE -> Icons.Rounded.Speed
    }

/** One metric over the hours: its [values] between 0 and 1, the text below each, and a second line of text. */
private class Curve(val metric: HourMetric, val values: List<Double>, val second: List<Double>?, val texts: List<String>, val under: List<String?>, val bars: Boolean) {
    companion object {
        fun of(metric: HourMetric, hours: List<Hour>, units: Units): Curve {
            fun scaled(low: Double, high: Double, of: (Hour) -> Double) = hours.map { ((of(it) - low) / (high - low)).coerceIn(0.0, 1.0) }
            fun chance(h: Hour) = h.chance?.takeIf { it >= 10 }?.let { "$it%" }
            return when (metric) {
                HourMetric.TEMPERATURE -> {
                    val low = hours.minOf { it.temp }
                    val high = maxOf(hours.maxOf { it.temp }, low + 4)
                    Curve(metric, scaled(low, high) { it.temp }, null, hours.map { units.temp(it.temp) }, hours.map(::chance), false)
                }
                HourMetric.RAIN -> Curve(metric, scaled(0.0, 100.0) { (it.chance ?: 0).toDouble() }, null, hours.map { "${it.chance ?: 0}%" }, hours.map { h -> if (h.snow > 0) units.snow(h.snow) else h.rain.takeIf { it >= 0.1 }?.let(units::rain) }, true)
                HourMetric.WIND -> {
                    val high = maxOf(hours.maxOf { maxOf(it.wind, it.gust ?: 0.0) }, 6.0)
                    Curve(metric, scaled(0.0, high) { it.wind }, scaled(0.0, high) { it.gust ?: it.wind }, hours.map { "${units.speed.of(it.wind).roundToInt()}" }, hours.map { compass(it.windFrom.toDouble()) }, false)
                }
                HourMetric.HUMIDITY -> Curve(metric, scaled(0.0, 100.0) { it.humidity.toDouble() }, null, hours.map { "${it.humidity}%" }, hours.map { units.temp(it.dew) }, false)
                HourMetric.UV -> Curve(metric, scaled(0.0, maxOf(hours.maxOf { it.uv ?: 0.0 }, 6.0)) { it.uv ?: 0.0 }, null, hours.map { "${(it.uv ?: 0.0).roundToInt()}" }, hours.map { null }, true)
                HourMetric.CLOUD -> Curve(metric, scaled(0.0, 100.0) { it.cloud.toDouble() }, null, hours.map { "${it.cloud}%" }, hours.map { null }, true)
                HourMetric.PRESSURE -> {
                    val middle = (hours.minOf { it.pressure } + hours.maxOf { it.pressure }) / 2
                    val half = maxOf(hours.maxOf { it.pressure } - middle, 5.0)
                    Curve(metric, scaled(middle - half, middle + half) { it.pressure }, null, hours.map { units.pressureNumber(it.pressure) }, hours.map { null }, false)
                }
            }
        }
    }
}

/**
 * The hours ahead: a line of symbols, a chart of the chosen metric and its numbers. Touching an hour tells the rest of it.
 * The strip scrolls sideways.
 */
@Composable
internal fun HourlyCard(f: Forecast, now: Instant, count: Int, metric: HourMetric, onMetric: (HourMetric) -> Unit, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val hours = remember(f, now.epochSecond / 3600, count) { f.hoursFrom(now).take(count) }
    if (hours.size < 2) return
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val picked = hours.firstOrNull { it.time == chosen }
    val curve = remember(metric, hours, units) { Curve.of(metric, hours, units) }
    val moving = decorativeMotion()
    val line = remember { Glide(curve.values.map { 0.0 }) }
    val gusts = remember { Glide(curve.second ?: curve.values.map { 0.0 }) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(curve) { if (moving) line.glide(curve.values, spec) else line.jump(curve.values) }
    LaunchedEffect(curve) { gusts.jump(curve.second ?: curve.values) }
    val tick = rememberTick()

    WeatherCard("Hour by hour", Icons.Rounded.Schedule, modifier) {
        Row(Modifier.padding(top = 4.dp).overMargin().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in HourMetric.entries) FilterChip(m == metric, { onMetric(m) }, { Text(m.label) }, leadingIcon = { Icon(m.icon, null, Modifier.size(18.dp)) }, shape = com.l0gic0l.materialradar.ui.theme.corner(if (m == metric) 16.dp else 10.dp))
        }
        AnimatedContent(
            picked?.let { it to HourWords.hour(it, units) }, Modifier.fillMaxWidth().padding(top = 6.dp).animateContentSize(),
            transitionSpec = { (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut()) }, label = "hour",
        ) { p ->
            Column(Modifier.fillMaxWidth()) {
                if (p == null) Text(HourWords.summary(metric, hours.take(24), units), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                else {
                    val (h, words) = p
                    Text("${WHEN.format(f.at(h.time))} ${units.hour(f.at(h.time))}, ${units.temp(h.temp)}, ${Condition.of(h.code).label(h.day).lowercase()}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(words, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
        Strip(f, hours, curve, line, gusts, hours.indexOf(picked), units) { i -> tick(); chosen = hours[i].time.takeIf { it != chosen } }
        if (curve.second != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { Key("Wind", scheme.primary, dashed = false); Key("Gusts", scheme.outline, dashed = true) }
    }
}

private val WHEN = DateTimeFormatter.ofPattern("EEE", Locale.US)

@Composable
internal fun Key(name: String, color: Color, dashed: Boolean) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp, 8.dp)) { drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), StrokeCap.Round, if (dashed) dash() else null) }
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun DrawScope.dash() = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()))

private val CELL = 54.dp
private val PLOT_TOP = 66.dp
private val PLOT = 74.dp
private val STRIP = 184.dp

@Composable
private fun Strip(f: Forecast, hours: List<Hour>, curve: Curve, line: Glide, gusts: Glide, chosen: Int, units: Units, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val glyphs = glyphColors()
    val dark = LocalDark.current
    val texts = rememberTextMeasurer(cacheSize = 256)
    val small = MaterialTheme.typography.labelMedium
    val number = MaterialTheme.typography.titleSmall
    val touch = remember { MutableInteractionSource() }
    Box(Modifier.padding(top = 10.dp).overMargin().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        Canvas(Modifier.width(CELL * hours.size).height(STRIP)) {
            val cell = CELL.toPx()
            val top = PLOT_TOP.toPx()
            val high = PLOT.toPx()
            fun x(i: Int) = (i + 0.5f) * cell
            // Night lies a shade darker behind the chart.
            var i = 0
            while (i < hours.size) {
                if (hours[i].day) { i++; continue }
                val from = i
                while (i < hours.size && !hours[i].day) i++
                val r = 14.dp.toPx()
                drawRoundRect(scheme.surfaceContainerHighest.copy(alpha = 0.55f), Offset(from * cell, 0f), Size((i - from) * cell, size.height), CornerRadius(r))
            }
            if (chosen >= 0) drawRoundRect(scheme.secondaryContainer, Offset(chosen * cell + 2.dp.toPx(), 0f), Size(cell - 4.dp.toPx(), size.height), CornerRadius(16.dp.toPx()))
            // The hour, and at midnight the new day.
            for ((k, h) in hours.withIndex()) {
                val at = f.at(h.time)
                val midnight = at.hour == 0 && k > 0
                val name = if (k == 0) "Now" else if (midnight) WHEN.format(at) else units.hour(at)
                centered(texts, name, small.copy(color = if (k == 0 || midnight) scheme.primary else scheme.onSurfaceVariant, fontWeight = if (k == 0 || midnight) FontWeight.Bold else FontWeight.Medium), x(k), 8.dp.toPx())
                val side = 28.dp.toPx()
                translate(x(k) - side / 2, 29.dp.toPx()) {
                    if (curve.metric == HourMetric.WIND) arrow(h.windFrom.toFloat(), side, scheme.primary)
                    else inset(0f, 0f, size.width - side, size.height - side) { weather(Condition.of(h.code), h.day, glyphs, 0f) }
                }
                centered(texts, curve.texts[k], number.copy(color = scheme.onSurface), x(k), top + high + 10.dp.toPx())
                curve.under[k]?.let { centered(texts, it, small.copy(color = if (curve.metric == HourMetric.TEMPERATURE) glyphs.rainInk(scheme.primary) else scheme.onSurfaceVariant), x(k), top + high + 28.dp.toPx()) }
            }
            val y = FloatArray(hours.size) { k -> top + high * (1 - line.now.getOrElse(k) { 0.0 }.toFloat()) }
            if (curve.bars) {
                val wide = 22.dp.toPx()
                val floor = top + high
                drawLine(scheme.outlineVariant, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
                for (k in hours.indices) {
                    val r = CornerRadius(4.dp.toPx())
                    if (floor - y[k] < 1f) continue
                    val color = when (curve.metric) { HourMetric.UV -> UvLevel.of(hours[k].uv ?: 0.0).grade.color(dark); HourMetric.CLOUD -> glyphs.shade; else -> if (hours[k].snow > 0) glyphs.snow else glyphs.rain }
                    drawPath(Path().apply { addRoundRect(RoundRect(Rect(x(k) - wide / 2, y[k], x(k) + wide / 2, floor), r, r, CornerRadius.Zero, CornerRadius.Zero)) }, color)
                }
            } else {
                val path = smooth(y, ::x)
                val area = Path().apply { addPath(path); lineTo(x(hours.lastIndex), top + high); lineTo(x(0), top + high); close() }
                drawPath(area, scheme.primary, alpha = 0.10f)
                if (curve.second != null) drawPath(smooth(FloatArray(hours.size) { k -> top + high * (1 - gusts.now.getOrElse(k) { 0.0 }.toFloat()) }, ::x), scheme.outline, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash()))
                val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(path, scheme.primary, style = stroke)
                for (k in setOf(0, chosen).filter { it >= 0 }) {
                    drawCircle(if (k == chosen) scheme.secondaryContainer else scheme.surfaceContainer, 6.5.dp.toPx(), Offset(x(k), y[k]))
                    drawCircle(scheme.primary, 4.5.dp.toPx(), Offset(x(k), y[k]))
                }
            }
        }
        Row(Modifier.height(STRIP)) {
            for ((k, h) in hours.withIndex()) {
                val says = remember(h, units, curve.metric) { "${WHEN.format(f.at(h.time))} ${units.hour(f.at(h.time))}, ${Condition.of(h.code).label(h.day)}, ${curve.metric.label} ${curve.texts[k]}" }
                Box(Modifier.width(CELL).fillMaxHeight().clickable(touch, null) { onPick(k) }.semantics { contentDescription = says; selected = k == chosen })
            }
        }
    }
}

/** The rain's blue is made for bars; as text it takes the theme's color where it would be too pale to read. */
private fun GlyphColors.rainInk(primary: Color) = if (line) primary else rain

private fun DrawScope.centered(texts: androidx.compose.ui.text.TextMeasurer, text: String, style: TextStyle, x: Float, y: Float) {
    val t = texts.measure(text, style, maxLines = 1, softWrap = false)
    drawText(t, topLeft = Offset(x - t.size.width / 2, y))
}

/** Points where the wind blows to, as a wind vane does not, but an arrow should. */
private fun DrawScope.arrow(from: Float, side: Float, color: Color) {
    rotate(from + 180, Offset(side / 2, side / 2)) {
        drawPath(Path().apply { moveTo(side * 0.5f, side * 0.14f); lineTo(side * 0.76f, side * 0.82f); lineTo(side * 0.5f, side * 0.66f); lineTo(side * 0.24f, side * 0.82f); close() }, color)
    }
}

/** A smooth line through [y] at evenly spaced points. */
internal fun smooth(y: FloatArray, x: (Int) -> Float): Path = Path().apply {
    if (y.isEmpty()) return@apply
    val m = tangents(y)
    moveTo(x(0), y[0])
    for (i in 0 until y.lastIndex) {
        val third = (x(i + 1) - x(i)) / 3
        cubicTo(x(i) + third, y[i] + m[i] / 3, x(i + 1) - third, y[i + 1] - m[i + 1] / 3, x(i + 1), y[i + 1])
    }
}
