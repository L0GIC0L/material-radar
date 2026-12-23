package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Hour
import com.l0gic0l.materialradar.data.Step
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.weather.HeatColors
import com.l0gic0l.materialradar.ui.weather.glyphColors
import com.l0gic0l.materialradar.ui.weather.heatColors
import com.l0gic0l.materialradar.ui.weather.rainLevel
import com.l0gic0l.materialradar.ui.weather.tangents

/** Rain by the quarter of an hour, from now to the last of [steps]. A third of the height each is light, moderate and heavy rain. */
@Composable
internal fun RainBars(f: Forecast, steps: List<Step>, about: String, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val glyphs = glyphColors()
    val scheme = MaterialTheme.colorScheme
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    Canvas(modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = about }) {
        val floor = size.height - 16.dp.toPx()
        for (i in 0..2) (floor - floor * i / 3).let { y -> drawLine(scheme.outlineVariant.copy(alpha = if (i == 0) 1f else 0.5f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
        val cell = size.width / steps.size
        val bar = (cell - 2.dp.toPx()).coerceAtMost(14.dp.toPx())
        val round = CornerRadius(minOf(3.dp.toPx(), bar / 2))
        steps.forEachIndexed { i, s ->
            if (s.rain < 0.02) return@forEachIndexed
            val high = (rainLevel(s.rain * 4) * floor).coerceIn(2.dp.toPx(), floor)
            val left = i * cell + (cell - bar) / 2
            drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, floor - high, left + bar, floor), round, round, CornerRadius.Zero, CornerRadius.Zero)) }, if (s.snow * 1.43 > s.rain * 0.5) glyphs.snow else glyphs.rain)
        }
        val marks = steps.indices.filter { i -> i > 0 && f.at(steps[i].time).minute == 0 }.map { it to units.hour(f.at(steps[it].time)) }
        labels(texts, small, listOf(0 to "Now") + marks, cell, floor + 2.dp.toPx())
    }
}

/** Words below a chart, each in the middle of its cell, as far as they keep clear of each other. */
private fun DrawScope.labels(texts: TextMeasurer, style: TextStyle, marks: List<Pair<Int, String>>, cell: Float, y: Float) {
    var end = -1f
    for ((i, word) in marks) {
        val t = texts.measure(word, style)
        val x = (i * cell + cell / 2 - t.size.width / 2).coerceIn(0f, size.width - t.size.width)
        if (x < end) continue
        drawText(t, topLeft = Offset(x, y))
        end = x + t.size.width + 8.dp.toPx()
    }
}

/** The temperature through [hours] as a line in its own colors, over the chance of rain as bars. */
@Composable
internal fun DayCurve(f: Forecast, hours: List<Hour>, modifier: Modifier = Modifier, high: Dp = 84.dp) {
    val units = LocalUnits.current
    val glyphs = glyphColors()
    val heat = heatColors()
    val scheme = MaterialTheme.colorScheme
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    if (hours.size < 2) return
    val low = remember(hours) { hours.minOf { it.temp } }
    val top = remember(hours) { hours.maxOf { it.temp } }
    val about = "From ${units.temp(low)} to ${units.temp(top)}"
    Canvas(modifier.fillMaxWidth().height(high).semantics { contentDescription = about }) {
        val head = 14.dp.toPx()
        val floor = size.height - 16.dp.toPx()
        val cell = size.width / hours.size
        val span = (top - low).coerceAtLeast(4.0)
        val y = FloatArray(hours.size) { i -> head + ((top - hours[i].temp) / span * (floor - head) * 0.62f).toFloat() }
        hours.forEachIndexed { i, h ->
            val chance = h.chance ?: 0
            if (chance >= 10) drawRoundRect(glyphs.rain.copy(alpha = 0.45f), Offset(i * cell + 1, floor - (floor - head) * chance / 100f), Size(cell - 2, (floor - head) * chance / 100f), CornerRadius(2.dp.toPx()))
        }
        val m = tangents(y)
        val line = Path().apply {
            moveTo(cell / 2, y[0])
            for (i in 1 until y.size) cubicTo(cell * (i - 0.5f) + cell / 3, y[i - 1] + m[i - 1] / 3, cell * (i + 0.5f) - cell / 3, y[i] - m[i] / 3, cell * (i + 0.5f), y[i])
        }
        drawPath(line, heatBrush(heat, low, top, y.min(), y.max()), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        for ((i, up) in listOf(hours.indexOfFirst { it.temp == top } to true, hours.indexOfFirst { it.temp == low } to false)) {
            val t = texts.measure(units.temp(hours[i].temp), small.copy(color = scheme.onSurface))
            drawText(t, topLeft = Offset((cell * (i + 0.5f) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), if (up) y[i] - t.size.height - 1.dp.toPx() else y[i] + 2.dp.toPx()))
        }
        labels(texts, small, hours.indices.filter { f.at(hours[it].time).hour % 6 == 0 }.map { it to units.hour(f.at(hours[it].time)) }, cell, floor + 2.dp.toPx())
    }
}

/** From the color of the highest temperature down to that of the lowest. */
private fun heatBrush(heat: HeatColors, low: Double, high: Double, top: Float, bottom: Float) =
    Brush.verticalGradient(List(5) { k -> (k / 4.0).let { heat.of(high + (low - high) * it, (1 - it).toFloat()) } }, startY = top, endY = maxOf(bottom, top + 1))

/** A day's range of temperatures within that of all the days shown, [from] and [to] being its lowest and highest. */
@Composable
internal fun RangeBar(low: Double, high: Double, from: Double, to: Double, modifier: Modifier = Modifier) {
    val heat = heatColors()
    val rail = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.height(5.dp)) {
        // A dot between the two numbers says nothing.
        if (size.width < 14.dp.toPx()) return@Canvas
        fun x(t: Double) = ((t - from) / (to - from).coerceAtLeast(1.0) * size.width).toFloat()
        val round = CornerRadius(size.height / 2)
        drawRoundRect(rail.copy(alpha = 0.6f), cornerRadius = round)
        val left = x(low).coerceAtMost(size.width - size.height)
        val wide = (x(high) - left).coerceAtLeast(size.height)
        drawRoundRect(Brush.horizontalGradient(List(4) { k -> heat.of(low + (high - low) * k / 3, k / 3f) }, left, left + wide), Offset(left, 0f), Size(wide, size.height), round)
    }
}
