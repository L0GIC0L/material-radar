package com.l0gic0l.materialradar.ui.radar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.map.MapColors
import com.l0gic0l.materialradar.radar.Kind
import com.l0gic0l.materialradar.radar.RadarPalette
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.ui.expressive.stackShape
import com.l0gic0l.materialradar.ui.theme.LocalCorners
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalScheme
import kotlin.math.roundToInt

/*
 * The choices for the map and the radar. The layers panel on the map and the radar page of Settings
 * show the same ones.
 */

/** The colors the radar's own Theme palette is made of. */
@Composable
internal fun radarTones(): Tones = LocalScheme.current.let { s -> Tones(s.primary.toArgb(), s.tertiary.toArgb(), s.error.toArgb(), LocalDark.current) }

@Composable
internal fun mapColors(style: MapStyle): MapColors {
    val s = LocalScheme.current
    val dark = LocalDark.current
    return remember(style, s, dark) { MapColors.of(style, dark, s.surface.toArgb(), s.onSurface.toArgb(), s.primary.toArgb()) }
}

/** A small picture of each map, side by side. */
@Composable
internal fun MapStyleChoice(selected: MapStyle, modifier: Modifier = Modifier, onSelect: (MapStyle) -> Unit) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (style in MapStyle.entries) {
            val colors = mapColors(style)
            Tile(style == selected, style.label, { onSelect(style) }, Modifier.weight(1f)) { Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) { miniature(style, colors) } }
        }
    }
}

/** A picture with its name below. The chosen one is rounder and has a ring. */
@Composable
private fun Tile(chosen: Boolean, name: String, onClick: () -> Unit, modifier: Modifier = Modifier, picture: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val round by animateDpAsState((if (chosen) 22.dp else 12.dp) * LocalCorners.current, MaterialTheme.motionScheme.fastSpatialSpec(), label = "tile")
    val ring by animateColorAsState(if (chosen) scheme.primary else Color.Transparent, label = "ring")
    val shape = RoundedCornerShape(round.coerceAtLeast(0.dp))
    Column(modifier.clip(RoundedCornerShape(12.dp)).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(bottom = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.border(3.dp, ring, shape).padding(5.dp).clip(RoundedCornerShape((round - 4.dp).coerceAtLeast(0.dp)))) { picture() }
        Text(
            name, style = MaterialTheme.typography.labelMedium, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
            color = if (chosen) scheme.primary else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A coast with two roads, in the colors of the map. */
internal fun DrawScope.miniature(style: MapStyle, c: MapColors) {
    val w = size.width
    val h = size.height
    val land = when (style) { MapStyle.SATELLITE -> Color(0xFF2F4630); MapStyle.TERRAIN -> Color(c.wood); else -> Color(c.land) }
    val water = if (style == MapStyle.SATELLITE) Color(0xFF0E2A47) else Color(c.water)
    drawRect(land)
    val coast = Path().apply { moveTo(w, 0f); lineTo(w * 0.62f, 0f); cubicTo(w * 0.5f, h * 0.3f, w * 0.86f, h * 0.42f, w * 0.68f, h * 0.66f); cubicTo(w * 0.6f, h * 0.8f, w * 0.72f, h * 0.9f, w * 0.7f, h); lineTo(w, h); close() }
    if (style == MapStyle.SATELLITE) {
        for ((x, y, r) in listOf(Triple(0.2f, 0.3f, 0.26f), Triple(0.45f, 0.8f, 0.22f), Triple(0.05f, 0.85f, 0.2f))) drawCircle(Color(0xFF55633C).copy(alpha = 0.7f), r * w, Offset(x * w, y * h))
    }
    if (style == MapStyle.TERRAIN) {
        val ink = Color(if (c.dark) 0x66000000 else 0x33000000)
        for (i in 0..3) {
            val x = w * (0.02f + i * 0.16f)
            drawPath(Path().apply { moveTo(x, h * 0.62f); lineTo(x + w * 0.11f, h * (0.3f + 0.05f * (i % 2))); lineTo(x + w * 0.15f, h * 0.62f); close() }, ink)
        }
    }
    drawPath(coast, water)
    drawLine(Color(c.highway), Offset(0f, h * 0.74f), Offset(w * 0.62f, h * 0.5f), h * 0.045f, StrokeCap.Round)
    drawLine(Color(c.road), Offset(w * 0.3f, 0f), Offset(w * 0.42f, h), h * 0.03f, StrokeCap.Round)
    drawCircle(Color(c.here), h * 0.06f, Offset(w * 0.36f, h * 0.61f))
}

/** Every palette as the band of colors it gives from drizzle to hail. */
@Composable
internal fun PaletteChoice(selected: RadarColors, modifier: Modifier = Modifier, onSelect: (RadarColors) -> Unit) {
    val tones = radarTones()
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in RadarColors.entries.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in row) {
                val band = remember(p, tones) { (0..12).map { Color(RadarPalette.color(p, tones, Kind.RAIN, 8 + it * 4.6)).copy(alpha = 1f) } }
                Tile(p == selected, p.label, { onSelect(p) }, Modifier.weight(1f)) { Canvas(Modifier.fillMaxWidth().height(34.dp)) { drawRect(Brush.horizontalGradient(band)) } }
            }
        }
    }
}

/** What can be drawn over the map, two side by side, with what each is. */
@Composable
internal fun OverlayChoice(selected: Set<Overlay>, modifier: Modifier = Modifier, onChange: (Set<Overlay>) -> Unit) {
    val rows = Overlay.entries.chunked(2)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (o in row) Switchable(o.label, o.note, o.symbol, o in selected, Modifier.weight(1f)) { on -> onChange(if (on) selected + o else selected - o) }
            if (row.size == 1) Box(Modifier.weight(1f))
        }
    }
}

/** A tile that is on or off: it fills with color and rounds its corners when it is on. */
@Composable
internal fun Switchable(title: String, note: String, icon: ImageVector, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val ground by animateColorAsState(if (on) scheme.primaryContainer else scheme.surfaceContainerHigh, spec, label = "ground")
    val ink by animateColorAsState(if (on) scheme.onPrimaryContainer else scheme.onSurface, spec, label = "ink")
    val round by animateDpAsState((if (on) 26.dp else 12.dp) * LocalCorners.current, MaterialTheme.motionScheme.fastSpatialSpec(), label = "round")
    val shape = RoundedCornerShape(round.coerceAtLeast(0.dp))
    Surface(modifier.clip(shape).toggleable(on, role = Role.Switch, onValueChange = onChange), shape = shape, color = ground, contentColor = ink) {
        Row(Modifier.heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (on) Icons.Rounded.Check else icon, null, Modifier.padding(end = 8.dp).height(20.dp))
                    val style = MaterialTheme.typography.titleSmall
                    Text(title, style = style, autoSize = TextAutoSize.StepBased(11.sp, style.fontSize, 0.25.sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                Text(note, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** A slider in percent, with its name and value above. */
@Composable
internal fun PercentSlider(title: String, value: Int, range: IntRange, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text("$value%", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Slider(value.toFloat(), { onChange((it / 5).roundToInt() * 5) }, valueRange = range.first.toFloat()..range.last.toFloat(), modifier = Modifier.semantics { contentDescription = title })
    }
}

/** A heading within a panel, with room above it. */
@Composable
internal fun PanelTitle(text: String, note: String? = null) {
    Column(Modifier.padding(top = 18.dp, bottom = 8.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
