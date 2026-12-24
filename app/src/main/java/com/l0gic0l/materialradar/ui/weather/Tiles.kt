package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialradar.core.compassWord
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Now
import com.l0gic0l.materialradar.ui.expressive.Fitting
import com.l0gic0l.materialradar.ui.expressive.blockShape
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.tint
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Wind, humidity and the like: a block of tiles, [columns] side by side. */
@Composable
internal fun DetailTiles(f: Forecast, now: Instant, columns: Int, modifier: Modifier = Modifier) {
    val n = remember(f, now.epochSecond / 300) { f.nowAt(now) }
    val tiles = listOf<@Composable (Shape, Modifier) -> Unit>(
        { s, m -> WindTile(n, s, m) }, { s, m -> UvTile(f, n, now, s, m) }, { s, m -> HumidityTile(n, s, m) },
        { s, m -> PressureTile(f, n, now, s, m) }, { s, m -> FeelsTile(n, s, m) }, { s, m -> SightTile(n, s, m) },
    )
    val rows = tiles.chunked(columns)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { row.forEachIndexed { c, tile -> tile(blockShape(r, rows.size, c, row.size), Modifier.weight(1f)) } }
        }
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, turn: Float, shape: Shape, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    // Larger letters need a taller tile.
    val tall = with(LocalDensity.current) { maxOf(158.dp, 14.sp.toDp() * (158f / 14)) }
    Surface(modifier.height(tall).semantics(mergeDescendants = true) {}, shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = tint(turn).strong)
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 8.dp).semantics { heading() })
            }
            content()
        }
    }
}

@Composable
private fun Value(text: String, unit: String? = null) {
    val small = SpanStyle(MaterialTheme.colorScheme.onSurfaceVariant, 0.5.em, MaterialTheme.typography.titleSmall.fontWeight)
    Fitting(buildAnnotatedString { append(text); if (unit != null) withStyle(small) { append(" $unit") } }, Modifier.padding(top = 8.dp), MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
}

@Composable
private fun Note(text: String, lines: Int = 2) =
    Text(text, autoSize = TextAutoSize.StepBased(9.sp, 14.sp, 0.25.sp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** The drawing beside the words of a tile: up to [size] wide, but never more than half of the tile. */
private fun RowScope.half(size: Dp) = Modifier.weight(1f, fill = false).widthIn(max = size).aspectRatio(1f)

/** From nothing to where it belongs when it is first seen, then along with the value. */
@Composable
internal fun swinging(to: Float, from: Float = 0f): Float {
    var there by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { there = true }
    val at by animateFloatAsState(if (there || !decorativeMotion()) to else from, MaterialTheme.motionScheme.slowSpatialSpec(), label = "swinging")
    return at
}

@Composable
private fun WindTile(n: Now, shape: Shape, modifier: Modifier) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val c = tint(0f)
    val turned = swinging(n.windFrom + 180f, n.windFrom + 90f)
    val texts = rememberTextMeasurer()
    val letters = MaterialTheme.typography.labelSmall
    Tile("Wind", Icons.Rounded.Air, 0f, shape, modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Value("${units.speed.of(n.wind).roundToInt()}", units.speed.label)
                Note("From the ${compassWord(n.windFrom.toDouble())}")
                n.gust?.let { Note("Gusts ${units.speed.of(it).roundToInt()}", 1) }
            }
            Canvas(half(78.dp)) {
                val r = size.minDimension / 2
                for (k in 0 until 36) {
                    val a = k * 10 * PI / 180
                    val long = if (k % 9 == 0) 0f else if (k % 3 == 0) 6.dp.toPx() else 3.5.dp.toPx()
                    if (long > 0) drawLine(scheme.outlineVariant, center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * r, center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * (r - long), 1.5.dp.toPx(), StrokeCap.Round)
                }
                for ((k, name) in listOf("N", "E", "S", "W").withIndex()) {
                    val t = texts.measure(name, letters.copy(color = if (k == 0) c.strong else scheme.onSurfaceVariant, fontWeight = FontWeight.Bold))
                    val a = k * PI / 2
                    val o = center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * (r - 6.dp.toPx())
                    drawText(t, topLeft = Offset(o.x - t.size.width / 2, o.y - t.size.height / 2))
                }
                // Where it blows to.
                rotate(turned, center) {
                    val l = r * 0.56f
                    drawPath(Path().apply { moveTo(center.x, center.y - l); lineTo(center.x + l * 0.52f, center.y + l * 0.78f); lineTo(center.x, center.y + l * 0.42f); lineTo(center.x - l * 0.52f, center.y + l * 0.78f); close() }, c.strong)
                }
            }
        }
    }
}

@Composable
private fun UvTile(f: Forecast, n: Now, now: Instant, shape: Shape, modifier: Modifier) {
    val today = f.daysFrom(now, 1).firstOrNull()
    val index = n.uv ?: 0.0
    val level = UvLevel.of(index)
    val most = maxOf(today?.uv ?: 0.0, index)
    Tile("UV index", Icons.Rounded.WbSunny, 40f, shape, modifier) {
        Value("${index.roundToInt()}", level.label)
        Note(if (n.day && UvLevel.of(most) > level) "Up to ${most.roundToInt()} today, ${UvLevel.of(most).label.lowercase()}" else if (n.day) level.advice else "The sun is down")
        Spacer(Modifier.weight(1f))
        Scale(listOf(Grade.GOOD to 2.5f, Grade.FAIR to 3f, Grade.HIGH to 2f, Grade.BAD to 3f, Grade.WORSE to 1.5f), (index / 12).toFloat())
    }
}

/** A scale in the colors of its steps, each as wide as its part, with a mark [at] a point between 0 and 1. */
@Composable
internal fun Scale(steps: List<Pair<Grade, Float>>, at: Float, modifier: Modifier = Modifier) {
    val dark = LocalDark.current
    val scheme = MaterialTheme.colorScheme
    val p = swinging(at.coerceIn(0f, 1f))
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val gap = 2.dp.toPx()
        val high = 6.dp.toPx()
        val y = size.height / 2
        val all = steps.sumOf { it.second.toDouble() }.toFloat()
        var x = 0f
        for ((grade, part) in steps) {
            val wide = part / all * (size.width - gap * (steps.size - 1))
            drawRoundRect(grade.color(dark), Offset(x, y - high / 2), Size(wide, high), CornerRadius(high / 2))
            x += wide + gap
        }
        val mark = (p * size.width).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx())
        drawCircle(scheme.surfaceContainer, 7.dp.toPx(), Offset(mark, y))
        drawCircle(scheme.onSurface, 4.5.dp.toPx(), Offset(mark, y))
    }
}

@Composable
private fun HumidityTile(n: Now, shape: Shape, modifier: Modifier) {
    val units = LocalUnits.current
    val c = tint(-30f)
    val scheme = MaterialTheme.colorScheme
    val part = swinging(n.humidity / 100f)
    Tile("Humidity", Icons.Rounded.Opacity, -30f, shape, modifier) {
        Value("${n.humidity}%")
        Note("${Feel.air(n.dew)}, dew point ${units.temp(n.dew)}")
        Spacer(Modifier.weight(1f))
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val high = 6.dp.toPx()
            val y = size.height / 2 - high / 2
            drawRoundRect(scheme.surfaceContainerHighest, Offset(0f, y), Size(size.width, high), CornerRadius(high / 2))
            drawRoundRect(c.strong, Offset(0f, y), Size((size.width * part).coerceAtLeast(high), high), CornerRadius(high / 2))
        }
    }
}

@Composable
private fun PressureTile(f: Forecast, n: Now, now: Instant, shape: Shape, modifier: Modifier) {
    val units = LocalUnits.current
    val c = tint(70f)
    val scheme = MaterialTheme.colorScheme
    val trend = remember(f, now.epochSecond / 1800) { Trend.of(f, now) }
    val at = swinging(((n.pressure - 970) / 80).toFloat().coerceIn(0f, 1f), 0.5f)
    Tile("Pressure", Icons.Rounded.Speed, 70f, shape, modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Value(units.pressureNumber(n.pressure))
                Text(units.pressure.label, style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant)
                trend?.let { Note(it.label, 1) }
            }
            Canvas(half(72.dp).padding(4.dp)) {
                val stroke = 7.dp.toPx()
                val box = Size(size.width - stroke, size.height - stroke)
                val o = Offset(stroke / 2, stroke / 2)
                drawArc(scheme.surfaceContainerHighest, 135f, 270f, false, o, box, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(c.strong, 135f, 270f * at, false, o, box, style = Stroke(stroke, cap = StrokeCap.Round))
                // An arrow for where it is going; level when it stays.
                val turn = when (trend) { Trend.FALLING_FAST -> 60f; Trend.FALLING -> 30f; Trend.RISING -> -30f; Trend.RISING_FAST -> -60f; else -> 0f }
                rotate(turn, center) {
                    val l = size.minDimension * 0.2f
                    drawLine(scheme.onSurface, center - Offset(l, 0f), center + Offset(l, 0f), 2.5.dp.toPx(), StrokeCap.Round)
                    drawLine(scheme.onSurface, center + Offset(l, 0f), center + Offset(l * 0.35f, -l * 0.6f), 2.5.dp.toPx(), StrokeCap.Round)
                    drawLine(scheme.onSurface, center + Offset(l, 0f), center + Offset(l * 0.35f, l * 0.6f), 2.5.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun FeelsTile(n: Now, shape: Shape, modifier: Modifier) {
    val units = LocalUnits.current
    Tile("Feels like", Icons.Rounded.Thermostat, 20f, shape, modifier) {
        Value(units.temp(n.feels))
        Note(Feel.reason(n), 3)
    }
}

@Composable
private fun SightTile(n: Now, shape: Shape, modifier: Modifier) {
    val units = LocalUnits.current
    Tile("Visibility", Icons.Rounded.Visibility, 100f, shape, modifier) {
        val v = n.visibility
        if (v == null) Note("Not known here") else {
            Value(units.distance(v))
            Note("${Feel.sight(v)}, ${n.cloud}% clouds")
        }
    }
}
