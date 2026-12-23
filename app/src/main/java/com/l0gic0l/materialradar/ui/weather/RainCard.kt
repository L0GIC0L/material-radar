package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant

/** Where a rate in mm/h stands between nothing and a cloudburst: a third each for light, moderate and heavy rain. */
internal fun rainLevel(rate: Double): Float = when {
    rate <= 0 -> 0f
    rate < 2.5 -> (rate / 2.5).toFloat() / 3
    rate < 7.6 -> (1 + ((rate - 2.5) / 5.1).toFloat()) / 3
    else -> (2 + ((rate - 7.6) / 22.4).toFloat().coerceAtMost(1f)) / 3
}

/** The next hours by the quarter: one line while it stays dry, a chart when something falls. */
@Composable
internal fun RainCard(f: Forecast, now: Instant, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val ahead = remember(f, now, units) { Words.rainAhead(f, now, units) } ?: return
    if (ahead.dry) {
        Surface(modifier.fillMaxWidth(), shape = corner(28.dp), color = scheme.surfaceContainer) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Umbrella, null, Modifier.size(18.dp), tint = scheme.primary)
                Text(ahead.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
            }
        }
        return
    }
    val colors = glyphColors()
    val steps = remember(f, now) { f.steps.filter { it.time + 900 > now.epochSecond } }
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelMedium.copy(color = scheme.onSurfaceVariant)
    val grow = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val moving = decorativeMotion()
    LaunchedEffect(Unit) { if (moving) grow.animateTo(1f, spec) else grow.snapTo(1f) }
    WeatherCard("The next hours", Icons.Rounded.Umbrella, modifier) {
        Text(ahead.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
        Canvas(Modifier.fillMaxWidth().height(116.dp).semantics { contentDescription = "Rain by the quarter of an hour. ${ahead.title}" }) {
            val names = listOf("Light", "Moderate", "Heavy").map { texts.measure(it, small) }
            val side = names.maxOf { it.size.width } + 10.dp.toPx()
            val wide = size.width - side
            val floor = size.height - 22.dp.toPx()
            for (i in 0..2) {
                val y = floor - floor * i / 3
                drawLine(scheme.outlineVariant.copy(alpha = if (i == 0) 1f else 0.5f), Offset(0f, y), Offset(wide, y), 1.dp.toPx())
                drawText(names[i], topLeft = Offset(wide + 10.dp.toPx(), y - floor / 6 - names[i].size.height / 2))
            }
            val cell = wide / steps.size
            val bar = (cell - 2.dp.toPx()).coerceAtMost(24.dp.toPx())
            val round = CornerRadius(minOf(4.dp.toPx(), bar / 2))
            steps.forEachIndexed { i, s ->
                val high = (rainLevel(s.rain * 4) * floor * grow.value).coerceIn(0f, floor)
                val left = i * cell + (cell - bar) / 2
                val snow = s.snow * 1.43 > s.rain * 0.5
                if (s.rain >= 0.02) drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, floor - high.coerceAtLeast(2.dp.toPx()), left + bar, floor), round, round, CornerRadius.Zero, CornerRadius.Zero)) }, if (snow) colors.snow else colors.rain)
                val at = f.at(s.time)
                if (at.minute == 0 && i > 1 || i == 0) {
                    val name = texts.measure(if (i == 0) "Now" else units.hour(at), small)
                    val x = (i * cell + cell / 2 - name.size.width / 2).coerceIn(0f, wide - name.size.width)
                    if (i == 0 || x > texts.measure("Now", small).size.width + 8.dp.toPx()) drawText(name, topLeft = Offset(x, floor + 5.dp.toPx()))
                }
            }
        }
    }
}
