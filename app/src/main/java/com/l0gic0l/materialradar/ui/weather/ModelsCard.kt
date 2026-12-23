@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StackedLineChart
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.ForecastModel
import com.l0gic0l.materialradar.data.ModelRun
import com.l0gic0l.materialradar.data.ModelRuns
import com.l0gic0l.materialradar.ui.expressive.ConnectedChoice
import com.l0gic0l.materialradar.ui.expressive.Fitting
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.tint
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException

internal object ModelWords {
    /** Highs further apart than this, in degrees Celsius, are different stories. */
    private const val APART = 3.0

    /** How far ahead the models tell the same story; empty when there is nothing to compare. */
    fun agreement(runs: ModelRuns, name: (Long) -> String): String {
        val spreads = runs.days.indices.map { i -> runs.runs.mapNotNull { it.highs[i] }.takeIf { it.size > 1 }?.let { it.max() - it.min() } }.takeWhile { it != null }.map { it!! }
        val first = spreads.indexOfFirst { it > APART }
        return when {
            spreads.isEmpty() -> ""
            first < 0 -> "They agree on all ${spreads.size} days"
            first == 0 -> "They disagree from the start"
            first == 1 -> "They agree for today, then drift apart"
            else -> "They agree through ${name(runs.days[first - 1])}, then drift apart"
        }
    }
}

/** Colors that stay apart for color-blind eyes; the marks differ in shape as well. */
private fun ForecastModel.color(dark: Boolean) = Color(
    when (this) {
        ForecastModel.BEST, ForecastModel.ECMWF -> if (dark) 0xFF4A93EE else 0xFF2A6FDB
        ForecastModel.GFS -> if (dark) 0xFFE0662F else 0xFFC2560C
        ForecastModel.ICON -> if (dark) 0xFF1FA878 else 0xFF0E8A6E
        ForecastModel.GEM -> if (dark) 0xFFD266B4 else 0xFF8A2F6B
    },
)

private fun DrawScope.mark(model: ForecastModel, c: Offset, r: Float, color: Color) {
    when (model) {
        ForecastModel.BEST, ForecastModel.ECMWF -> drawCircle(color, r, c)
        ForecastModel.GFS -> drawRoundRect(color, Offset(c.x - r * 0.9f, c.y - r * 0.9f), Size(r * 1.8f, r * 1.8f), CornerRadius(r * 0.3f))
        ForecastModel.ICON -> drawPath(Path().apply { moveTo(c.x, c.y - r * 1.15f); lineTo(c.x + r * 1.1f, c.y + r * 0.8f); lineTo(c.x - r * 1.1f, c.y + r * 0.8f); close() }, color)
        ForecastModel.GEM -> rotate(45f, c) { drawRoundRect(color, Offset(c.x - r * 0.85f, c.y - r * 0.85f), Size(r * 1.7f, r * 1.7f), CornerRadius(r * 0.25f)) }
    }
}

private enum class What(val label: String, val of: (ModelRun) -> List<Double?>) { HIGH("Highs", { it.highs }), LOW("Lows", { it.lows }), RAIN("Rain", { it.rain }) }

private val SHORT = DateTimeFormatter.ofPattern("EEEEE", Locale.US)
private val NAME = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val DATED = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

/** What four weather services make of the same days: the closer the lines, the surer the forecast. */
@Composable
internal fun ModelsCard(f: Forecast, now: Instant, load: suspend () -> ModelRuns, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var runs by remember(load) { mutableStateOf<ModelRuns?>(null) }
    var failed by remember(load) { mutableStateOf(false) }
    var again by remember(load) { mutableIntStateOf(0) }
    LaunchedEffect(load, again) {
        failed = false
        try {
            runs = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    WeatherCard("Models compared", Icons.Rounded.StackedLineChart, modifier, tint = tint(-60f).strong) {
        val all = runs
        if (all == null || all.runs.size < 2) {
            Box(Modifier.fillMaxWidth().heightIn(min = 150.dp), Alignment.Center) {
                if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("The comparison could not be loaded", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                    FilledTonalButton({ again++ }, Modifier.padding(top = 8.dp)) { Text("Try again") }
                } else if (all != null) Text("There is only one model for this place", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                else LoadingIndicator()
            }
            return@WeatherCard
        }
        val today = now.atZone(f.zoneId).toLocalDate()
        fun date(day: Long) = Instant.ofEpochSecond(day).atZone(f.zoneId).toLocalDate()
        Text(ModelWords.agreement(all) { NAME.format(date(it)) }, style = type.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
        var what by rememberSaveable { mutableStateOf(What.HIGH) }
        var picked by rememberSaveable { mutableIntStateOf(-1) }
        ConnectedChoice(What.entries.map { it.label }, what.ordinal) { what = What.entries[it] }
        Lines(all, what, picked, { SHORT.format(date(it)) }) { picked = if (picked == it) -1 else it }
        Values(all, what, picked, if (picked < 0) "Average" else all.days[picked].let { d -> if (date(d) == today) "Today" else DATED.format(date(d)) })
    }
}

@Composable
private fun Lines(all: ModelRuns, what: What, picked: Int, name: (Long) -> String, onPick: (Int) -> Unit) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelMedium.copy(color = scheme.onSurfaceVariant)
    val tick = rememberTick()
    val moving = decorativeMotion()
    val draw = remember(what) { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(draw) { draw.animateTo(1f, androidx.compose.animation.core.tween(700)) }
    val values = all.runs.map { it to what.of(it) }
    val known = values.flatMap { it.second }.filterNotNull()
    if (known.isEmpty()) return
    // Rain starts at nothing; temperatures start where they are.
    val low = if (what == What.RAIN) 0.0 else known.min()
    val high = maxOf(known.max(), low + if (what == What.RAIN) 5.0 else 6.0)
    val left = 40.dp
    Canvas(
        Modifier.padding(top = 12.dp).fillMaxWidth().height(172.dp)
            .pointerInput(all) { detectTapGestures { o -> val from = left.toPx(); ((o.x - from) / ((size.width - from) / all.days.size)).toInt().takeIf { o.x > from && it in all.days.indices }?.let { tick(); onPick(it) } } }
            .semantics { contentDescription = "${what.label} of the next ${all.days.size} days after ${all.runs.joinToString { it.model.label }}" },
    ) {
        val from = left.toPx()
        val floor = size.height - 22.dp.toPx()
        val top = 8.dp.toPx()
        val cell = (size.width - from) / all.days.size
        fun x(i: Int) = from + (i + 0.5f) * cell
        fun y(v: Double) = (floor - (v - low) / (high - low) * (floor - top - 6.dp.toPx())).toFloat() - if (what == What.RAIN) 0f else 6.dp.toPx()
        if (picked >= 0) drawRoundRect(scheme.surfaceContainerHighest, Offset(from + picked * cell, 0f), Size(cell, size.height), CornerRadius(12.dp.toPx()))
        for (k in 0..2) {
            val v = low + (high - low) * k / 2
            val line = y(v)
            drawLine(scheme.outlineVariant.copy(alpha = 0.6f), Offset(from, line), Offset(size.width, line), 1.dp.toPx())
            val label = texts.measure(if (what == What.RAIN) units.rainNumber(v) else units.temp(v), small)
            drawText(label, topLeft = Offset(from - 8.dp.toPx() - label.size.width, line - label.size.height / 2))
        }
        all.days.forEachIndexed { i, d -> texts.measure(name(d), small).let { drawText(it, topLeft = Offset(x(i) - it.size.width / 2, size.height - it.size.height)) } }
        clipRect(right = from + (size.width - from) * draw.value) {
            for ((run, list) in values) {
                val color = run.model.color(dark)
                val points = list.indices.filter { list[it] != null }
                val path = Path().apply { points.forEachIndexed { k, i -> if (k == 0) moveTo(x(i), y(list[i]!!)) else lineTo(x(i), y(list[i]!!)) } }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (i in points) {
                    mark(run.model, Offset(x(i), y(list[i]!!)), 5.5.dp.toPx(), if (i == picked) scheme.surfaceContainerHighest else scheme.surfaceContainer)
                    mark(run.model, Offset(x(i), y(list[i]!!)), 3.8.dp.toPx(), color)
                }
            }
        }
    }
}

/** The legend, with the numbers of the chosen day, or of all of them on average. */
@Composable
private fun Values(all: ModelRuns, what: What, picked: Int, title: String) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    Text(title, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (run in all.runs) {
            val list = what.of(run)
            val v = if (picked >= 0) list[picked] else list.filterNotNull().let { if (it.isEmpty()) null else it.average() }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(12.dp)) { mark(run.model, center, 4.5.dp.toPx(), run.model.color(dark)) }
                    Fitting(run.model.label, Modifier.padding(start = 4.dp), MaterialTheme.typography.labelMedium, scheme.onSurfaceVariant)
                }
                Fitting(v?.let { if (what == What.RAIN) units.rain(it) else units.temp(it) } ?: "–", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}
