@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.radar

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopSpeed
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.radar.GreatStorm
import com.l0gic0l.materialradar.radar.Site
import com.l0gic0l.materialradar.radar.Sites
import com.l0gic0l.materialradar.ui.expressive.Badge
import com.l0gic0l.materialradar.ui.expressive.ConnectedChoice
import com.l0gic0l.materialradar.ui.expressive.ShapeBadge
import com.l0gic0l.materialradar.ui.expressive.Stack
import com.l0gic0l.materialradar.ui.expressive.TabPages
import com.l0gic0l.materialradar.ui.theme.LocalCorners
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * A panel over the map with a title and a cross. At the [side] it is a card of its own; along the bottom it
 * can also be pulled down by its head.
 */
@Composable
internal fun PanelFrame(title: String, subtitle: String?, side: Boolean, onClose: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    val back = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val big = 28.dp * LocalCorners.current
    Surface(
        modifier.offset { IntOffset(0, pulled.value.roundToInt()) },
        shape = if (side) RoundedCornerShape(big) else RoundedCornerShape(topStart = big, topEnd = big),
        color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 8.dp,
    ) {
        Column {
            Column(
                if (side) Modifier else Modifier.draggable(
                    rememberDraggableState { d -> scope.launch { pulled.snapTo((pulled.value + d).coerceAtLeast(0f)) } }, Orientation.Vertical,
                    onDragStopped = { speed -> if (onClose != null && (pulled.value > 220 || speed > 1500)) onClose() else pulled.animateTo(0f, back) },
                ),
            ) {
                if (!side) Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(36.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = if (side) 12.dp else 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (onClose != null) IconButton(onClose) { Icon(Icons.Rounded.Close, "Close") }
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                content()
                Spacer(Modifier.height(16.dp).windowInsetsBottomHeight(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
            }
        }
    }
}

/** What the map shows and how, on four pages. */
@Composable
internal fun LayersContent(prefs: RadarPrefs, onChange: (RadarPrefs.() -> RadarPrefs) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ConnectedChoice(listOf("Overlays", "Radar", "Map", "Loop"), tab, Modifier.padding(top = 4.dp, bottom = 12.dp)) { tab = it }
    TabPages(tab) { page ->
        Column {
            when (page) {
                0 -> OverlayChoice(prefs.overlays) { onChange { copy(overlays = it) } }
                1 -> RadarChoices(prefs, onChange)
                2 -> {
                    MapStyleChoice(prefs.map) { onChange { copy(map = it) } }
                    PanelTitle("Clouds from space", "Satellite pictures under the radar")
                    ConnectedChoice(SatelliteKind.entries.map { it.label }, prefs.satellite.ordinal, perRow = 2) { onChange { copy(satellite = SatelliteKind.entries[it]) } }
                    Spacer(Modifier.height(12.dp))
                    Toggle("Turn the map with two fingers", prefs.rotate) { onChange { copy(rotate = it) } }
                }
                else -> LoopChoices(prefs, onChange)
            }
        }
    }
}

@Composable
private fun RadarChoices(prefs: RadarPrefs, onChange: (RadarPrefs.() -> RadarPrefs) -> Unit) {
    ConnectedChoice(Product.entries.map { it.label }, prefs.product.ordinal, perRow = 2) { onChange { copy(product = Product.entries[it]) } }
    Text(prefs.product.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    PanelTitle("Colors")
    PaletteChoice(prefs.colors) { onChange { copy(colors = it) } }
    PercentSlider("Opacity", prefs.opacity, 20..100, Modifier.padding(top = 18.dp)) { onChange { copy(opacity = it) } }
    Toggle("Sharper up close", prefs.sharp) { onChange { copy(sharp = it) } }
    Toggle("Smooth", prefs.smooth) { onChange { copy(smooth = it) } }
    Toggle("Hide very weak echoes", prefs.hideWeak) { onChange { copy(hideWeak = it) } }
    Toggle("Show the color scale", prefs.legend) { onChange { copy(legend = it) } }
}

@Composable
private fun LoopChoices(prefs: RadarPrefs, onChange: (RadarPrefs.() -> RadarPrefs) -> Unit) {
    Text("Past", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
    ConnectedChoice(LoopLength.entries.map { it.label }, prefs.length.ordinal) { onChange { copy(length = LoopLength.entries[it]) } }
    PanelTitle("Forecast", "From NOAA's HRRR model, where it covers the map")
    ConnectedChoice(LookAhead.entries.map { it.label }, prefs.ahead.ordinal) { onChange { copy(ahead = LookAhead.entries[it]) } }
    PanelTitle("A picture every", "With more of them it is closer to what happened, and loads longer")
    ConnectedChoice(LoopStep.entries.map { it.label }, prefs.step.ordinal) { onChange { copy(step = LoopStep.entries[it]) } }
    PanelTitle("Speed")
    ConnectedChoice(LoopSpeed.entries.map { it.label }, prefs.speed.ordinal) { onChange { copy(speed = LoopSpeed.entries[it]) } }
    Spacer(Modifier.height(12.dp))
    Toggle("Smooth motion", prefs.glide) { onChange { copy(glide = it) } }
    Toggle("Play by itself", prefs.autoPlay) { onChange { copy(autoPlay = it) } }
}

@Composable
internal fun Toggle(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Switch) { onChange(!on) }.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(on, onChange)
    }
}

/** The radar stations around the middle of the map, to look through a single one. */
@Composable
internal fun StationsContent(center: LatLon, active: Site?, velocity: Boolean, sitesShown: Boolean, onPick: (Site) -> Unit, onVelocity: (Boolean) -> Unit, onLeave: () -> Unit, onShowSites: (Boolean) -> Unit) {
    val units = LocalUnits.current
    if (active != null) {
        ConnectedChoice(listOf("Rain and snow", "Wind"), if (velocity) 1 else 0, Modifier.padding(top = 4.dp)) { onVelocity(it == 1) }
        Text(
            if (velocity) "Wind toward the station and away from it. Both side by side can be a rotating storm." else "The echo as this station measures it, every four to ten minutes.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp),
        )
        Button(onLeave, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Icon(Icons.Rounded.Public, null, Modifier.padding(end = 8.dp).size(20.dp)); Text("Back to all radars") }
    } else {
        Text("One station up close: finer than the mosaic, and with the wind inside the storm.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
    }
    val near = remember(center) { Sites.all.sortedBy { it.at.distanceTo(center) }.take(6) }
    Stack(near) { s, shape ->
        PickRow(s.name, "${s.id}, ${units.distance(center.distanceTo(s.at))} ${compass(center.bearingTo(s.at))}", Icons.Rounded.SettingsInputAntenna, s.id == active?.id, shape) { onPick(s) }
    }
    Spacer(Modifier.height(8.dp))
    Toggle("Show all stations on the map", sitesShown, onShowSites)
}

/** The archive: a moment to pick, and storms to look back at. */
@Composable
internal fun PastContent(now: Instant, zone: ZoneId, onPick: (Instant) -> Unit, onStorm: (GreatStorm) -> Unit) {
    val units = LocalUnits.current
    var picking by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableStateOf(now.atZone(zone).toLocalDate().minusDays(1).toString()) }
    var hour by rememberSaveable { mutableIntStateOf(15) }
    val date = LocalDate.parse(day)
    fun back(hours: Long) = onPick(Instant.ofEpochSecond((now.epochSecond - hours * 3600) / 300 * 300))
    Text("Two hours of radar from any day since November 2010, over the lower 48 states, with the warnings of the time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    PanelTitle("Go back")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((name, hours) in listOf("6 h" to 6L, "12 h" to 12L, "1 day" to 24L, "1 week" to 168L)) FilledTonalButton({ back(hours) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text(name, maxLines = 1) }
    }
    Surface(shape = corner(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(top = 10.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ picking = true }) { Icon(Icons.Rounded.Event, null, Modifier.padding(end = 8.dp)); Text(DAY.format(date), style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.weight(1f))
                Text(units.hour(date.atTime(hour, 0).atZone(zone)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Slider(hour.toFloat(), { hour = it.roundToInt() }, valueRange = 0f..23f, steps = 22, modifier = Modifier.semantics { contentDescription = "Hour of the day" })
            Button({ onPick(date.atTime(hour, 0).atZone(zone).toInstant()) }, Modifier.fillMaxWidth(), enabled = date.atTime(hour, 0).atZone(zone).toInstant() < now.minusSeconds(1800)) {
                Icon(Icons.Rounded.History, null, Modifier.padding(end = 8.dp).size(20.dp))
                Text("Show")
            }
        }
    }
    PanelTitle("Storms to remember")
    Stack(GreatStorm.entries.reversed()) { s, shape -> PickRow(s.title, s.note, Icons.Rounded.History, false, shape) { onStorm(s) } }

    if (picking) {
        val first = LocalDate.of(2010, 11, 14)
        val today = now.atZone(zone).toLocalDate()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = first.year..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().let { it >= first && it <= today }
            },
        )
        DatePickerDialog(
            { picking = false },
            confirmButton = { TextButton({ state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }; picking = false }) { Text("OK") } },
            dismissButton = { TextButton({ picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)

/** Something to choose from a list in a panel. */
@Composable
internal fun PickRow(title: String, note: String, icon: ImageVector, chosen: Boolean, shape: androidx.compose.ui.graphics.Shape, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = shape, color = if (chosen) scheme.primaryContainer else scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(icon, Badge.COOKIE, if (tint != Color.Unspecified) tint else if (chosen) scheme.primary else scheme.secondaryContainer, if (chosen) scheme.onPrimary else scheme.onSecondaryContainer, size = 40.dp, active = chosen)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}
