@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.radar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Severity
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mark
import com.l0gic0l.materialradar.radar.Marks
import com.l0gic0l.materialradar.radar.Reading
import com.l0gic0l.materialradar.radar.Site
import com.l0gic0l.materialradar.radar.Tapped
import com.l0gic0l.materialradar.radar.Telling
import com.l0gic0l.materialradar.ui.expressive.Badge
import com.l0gic0l.materialradar.ui.expressive.ShapeBadge
import com.l0gic0l.materialradar.ui.expressive.stackShape
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import java.time.Instant

/** What is at the point that was touched: the echo, what lies over it, and the weather there. */
@Composable
internal fun TapContent(
    tapped: Tapped,
    reading: Reading?,
    strip: List<Int>,
    state: LoopState,
    now: Instant,
    saved: Boolean,
    read: suspend (String) -> String?,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onStation: (Site) -> Unit,
) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val (title, note) = reading?.let { Telling.of(it, units) } ?: ("Nothing on the radar" to if (state.slot?.ahead == true) "in the forecast for this time" else "at this time")
    Surface(shape = corner(24.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = strip.getOrElse(state.index) { 0 }
                Box(Modifier.size(20.dp).background(if (color == 0) scheme.outlineVariant else Color(color), CircleShape))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            if (strip.any { it != 0 }) Strip(strip, state, Modifier.padding(top = 12.dp))
        }
    }
    val cards = tapped.marks.size + (tapped.alerts?.count { a -> tapped.marks.none { it.title == a.event } } ?: 0)
    if (cards > 0) Column(Modifier.padding(top = 10.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var i = 0
        for (m in tapped.marks) MarkCard(m, stackShape(i++, cards), read)
        // The county-wide ones are not drawn as shapes, so they come from the weather service itself.
        for (a in tapped.alerts.orEmpty().filter { a -> tapped.marks.none { it.title == a.event } }) AlertRow(a, stackShape(i++, cards))
    }
    Ahead(tapped.forecast, tapped.loading, now, Modifier.padding(top = 10.dp))
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onOpen, Modifier.weight(1f), enabled = tapped.name != null) { Text("Full forecast", maxLines = 1) }
        FilledTonalButton(onSave, Modifier.weight(1f), enabled = tapped.name != null && !saved) {
            Icon(if (saved) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd, null, Modifier.padding(end = 8.dp).size(20.dp))
            Text(if (saved) "Saved" else "Save place", maxLines = 1)
        }
    }
    tapped.near?.let { site ->
        TextButton({ onStation(site) }, Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.SettingsInputAntenna, null, Modifier.padding(end = 8.dp).size(20.dp))
            Text("Look through ${site.id} ${site.name}", maxLines = 1)
        }
    }
}

/** What the whole loop has at this point, with a mark at the picture on show. */
@Composable
private fun Strip(strip: List<Int>, state: LoopState, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier.fillMaxWidth().height(14.dp).clip(CircleShape)) {
        drawRect(scheme.surfaceContainerHighest)
        val w = size.width / strip.size.coerceAtLeast(1)
        strip.forEachIndexed { i, c -> if (c != 0) drawRect(Color(c), Offset(i * w - 0.5f, 0f), Size(w + 1, size.height)) }
        val x = (state.index + 0.5f) * w
        drawRect(scheme.surfaceContainerHigh, Offset(x - 3.dp.toPx(), 0f), Size(6.dp.toPx(), size.height))
        drawRect(scheme.primary, Offset(x - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
    }
}

/** A warning, a storm, a report: its name, what is said about it, and the bulletin behind it on request. */
@Composable
private fun MarkCard(m: Mark, shape: Shape, read: suspend (String) -> String?) {
    val scheme = MaterialTheme.colorScheme
    var open by remember(m) { mutableStateOf(false) }
    var bulletin by remember(m) { mutableStateOf<String?>(null) }
    var failed by remember(m) { mutableStateOf(false) }
    LaunchedEffect(open) { if (open && bulletin == null && m.more != null) read(m.more).let { bulletin = it; failed = it == null } }
    val ink = if (Marks.light(m.color)) Color(0xFF101010) else Color.White
    Surface(shape = shape, color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row {
                ShapeBadge(m.icon.symbol, Badge.COOKIE, Color(m.color), ink, size = 40.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (m.text.isNotEmpty()) Text(m.text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    if (m.more != null) TextButton({ open = !open; failed = false }) { Text(if (open) "Less" else "Read the bulletin") }
                }
            }
            AnimatedVisibility(open) {
                when {
                    bulletin != null -> Text(bulletin!!, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    failed -> Text("The bulletin could not be fetched.", style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                    else -> LoadingIndicator(Modifier.size(40.dp))
                }
            }
        }
    }
}

@Composable
private fun AlertRow(a: Alert, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    var open by remember(a.id) { mutableStateOf(false) }
    val bad = a.severity <= Severity.SEVERE
    Surface(onClick = { open = !open }, shape = shape, color = if (bad) scheme.errorContainer else scheme.surfaceContainerHigh, contentColor = if (bad) scheme.onErrorContainer else scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, null, Modifier.size(24.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(a.event, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(a.headline, style = MaterialTheme.typography.bodyMedium)
                }
            }
            AnimatedVisibility(open) { Text(listOf(a.text, a.instruction).filter { it.isNotBlank() }.joinToString("\n\n"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp)) }
        }
    }
}

/** The next hours at the point, as far as they have arrived. */
@Composable
private fun Ahead(f: Forecast?, loading: Boolean, now: Instant, modifier: Modifier) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    Surface(shape = corner(24.dp), color = scheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth().heightIn(min = 112.dp)) {
        if (f == null) {
            Box(contentAlignment = Alignment.Center) { if (loading) LoadingIndicator() else Text("No forecast for this point", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
            return@Surface
        }
        Column(Modifier.padding(vertical = 14.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                WeatherIcon(f.now.code, f.now.day, size = 44.dp, moving = true, named = false)
                Text(units.temp(f.now.temp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(Condition.of(f.now.code).label(f.now.day), style = MaterialTheme.typography.titleSmall)
                    Text("Feels like ${units.temp(f.now.feels)}, wind ${units.speed(f.now.wind)}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                for (h in f.hoursFrom(now).drop(1).take(24)) Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(units.hour(f.at(h.time)), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    WeatherIcon(h.code, h.day, size = 26.dp)
                    Text(units.temp(h.temp), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
internal fun MapChip(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, strong: Boolean = false, note: String? = null, dot: Color? = null, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier, shape = corner(22.dp), shadowElevation = 3.dp,
        color = if (strong) scheme.primaryContainer else scheme.surfaceContainer.copy(alpha = 0.96f), contentColor = if (strong) scheme.onPrimaryContainer else scheme.onSurface,
    ) {
        Row(Modifier.heightIn(min = 44.dp).padding(start = 14.dp, end = if (trailing == null) 16.dp else 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.padding(end = 10.dp).size(20.dp))
            if (dot != null) Box(Modifier.padding(end = 10.dp).size(12.dp).background(dot, CircleShape))
            Column(Modifier.weight(1f, fill = false)) {
                Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = if (strong) scheme.onPrimaryContainer else scheme.onSurfaceVariant, maxLines = 1)
            }
            trailing?.invoke()
        }
    }
}
