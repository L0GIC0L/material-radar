package com.l0gic0l.materialradar.ui.weather

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LifecycleStartEffect
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.map.Eye
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.Pin
import com.l0gic0l.materialradar.radar.Layer
import com.l0gic0l.materialradar.radar.MapWindow
import com.l0gic0l.materialradar.radar.RadarEngine
import com.l0gic0l.materialradar.radar.Screen
import com.l0gic0l.materialradar.radar.Viewport
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.pressScale
import com.l0gic0l.materialradar.ui.radar.mapColors
import com.l0gic0l.materialradar.ui.radar.radarTones
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Still maps that were shown lately, for turning back to a page. */
private object Stills {
    private data class Key(val style: Int, val view: Viewport)

    private val all = object : LinkedHashMap<Key, ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, ImageBitmap>?) = size > 4
    }

    operator fun get(style: String, view: Viewport) = all[Key(style.hashCode(), view)]
    operator fun set(style: String, view: Viewport, picture: ImageBitmap) { all[Key(style.hashCode(), view)] = picture }
}

/** Keeps the picture of the radar for a canvas to draw. */
@Stable
private class CardScreen : Screen {
    var picture by mutableStateOf<Pair<ImageBitmap, MapWindow>?>(null)
        private set

    /** Taken in turns, so that the one on the screen is left alone while the next is written. */
    private val copies = arrayOfNulls<Bitmap>(2)
    private val over = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
        if (layer != Layer.RADAR) return
        if (picture == null || window == null) { this.picture = null; return }
        copies.reverse()
        val copy = copies[0]?.takeIf { it.width == picture.width && it.height == picture.height } ?: createBitmap(picture.width, picture.height).also { copies[0] = it }
        android.graphics.Canvas(copy).drawBitmap(picture, 0f, 0f, over)
        this.picture = copy.asImageBitmap() to window
    }
}

/** The last hour of radar around a place, playing by itself on a still map. A tap opens the real one. */
@Composable
internal fun RadarCard(place: Place, zone: ZoneId, engine: (CoroutineScope) -> RadarEngine, active: Boolean, modifier: Modifier = Modifier, onOpen: () -> Unit) = key(place.at) {
    val at = place.at
    val prefs = LocalPrefs.current.radar
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val screen = remember { CardScreen() }
    val radar = remember { engine(scope).also { it.screen = screen } }
    val tones = radarTones()
    val moving = decorativeMotion()
    val press = remember { MutableInteractionSource() }
    val colors = mapColors(prefs.map)
    val style = remember(prefs.map, colors, place.name) { BaseMap.json(prefs.map, colors, listOf(Pin(at, "place", place.name))) }
    LaunchedEffect(prefs, tones, moving) {
        radar.configure(prefs.copy(length = LoopLength.HOUR, step = LoopStep.COARSE, ahead = LookAhead.OFF, satellite = SatelliteKind.OFF, overlays = emptySet(), autoPlay = moving), tones)
    }
    LifecycleStartEffect(active) {
        radar.active(active)
        onStopOrDispose { radar.active(false) }
    }
    Surface(onOpen, modifier.fillMaxWidth().pressScale(press, 0.98f).semantics { contentDescription = "Radar, opens the map" }, shape = corner(28.dp), color = scheme.surfaceContainer, interactionSource = press) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(208.dp).clipToBounds()) {
            val density = LocalDensity.current.density
            val view = Viewport(at, 7.0, maxWidth.value.roundToInt().toFloat(), maxHeight.value.roundToInt().toFloat())
            LaunchedEffect(view) { radar.look(view) }
            val host = LocalMapHost.current
            var map by remember(style, view) { mutableStateOf(Stills[style, view]) }
            LaunchedEffect(host, style, view) { if (map == null) host?.still(style, view, density)?.asImageBitmap()?.let { Stills[style, view] = it; map = it } }
            map?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
            Canvas(Modifier.fillMaxSize()) {
                screen.picture?.let { (picture, window) ->
                    val eye = Eye(view.center, view.zoom, 0.0)
                    val out = FloatArray(2)
                    eye.toScreen(window.x.toDouble() / window.world, window.y.toDouble() / window.world, view.width, view.height, out)
                    val scale = eye.world / window.world * density
                    drawImage(
                        picture, dstOffset = IntOffset((out[0] * density).roundToInt(), (out[1] * density).roundToInt()), dstSize = IntSize((window.width * scale).roundToInt(), (window.height * scale).roundToInt()),
                        alpha = prefs.opacity / 100f, filterQuality = if (prefs.smooth) FilterQuality.Low else FilterQuality.None,
                    )
                }
                drawCircle(Color.White, 7.dp.toPx())
                drawCircle(scheme.primary, 4.5.dp.toPx())
            }
            TimeChip(radar, zone, Modifier.padding(12.dp))
            Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).background(scheme.primaryContainer, corner(14.dp)).padding(8.dp)) { Icon(Icons.Rounded.OpenInFull, null, Modifier.size(18.dp), tint = scheme.onPrimaryContainer) }
            Credits(radar, prefs.map, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp, end = 64.dp))
        }
    }
}

@Composable
private fun TimeChip(radar: RadarEngine, zone: ZoneId, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val state by radar.state.collectAsState()
    val time = state.slot?.takeIf { state.problem == null }?.let { LocalUnits.current.time(Instant.ofEpochSecond(it.time).atZone(zone)) }
    Row(modifier.background(scheme.surfaceContainer.copy(alpha = 0.92f), corner(14.dp)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Radar, null, Modifier.size(18.dp), tint = scheme.primary)
        Text(if (time != null) "Radar, $time" else "Radar", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = scheme.onSurface, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Credits(radar: RadarEngine, map: MapStyle, modifier: Modifier) {
    val from by remember(radar) { radar.state.map { it.credits }.distinctUntilChanged() }.collectAsState(emptyList())
    Text((listOf(BaseMap.credit(map)) + from).joinToString(", "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f), corner(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}
