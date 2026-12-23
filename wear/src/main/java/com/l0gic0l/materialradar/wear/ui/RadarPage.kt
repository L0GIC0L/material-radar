package com.l0gic0l.materialradar.wear.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.TimeSource
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.material3.timeTextSeparator
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.WindLayer
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.RadarModel
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.radar.SlotWords
import com.l0gic0l.materialradar.ui.radar.mapColors
import com.l0gic0l.materialradar.ui.radar.radarTones
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** So far the crown is turned to come one level of the map closer. */
private val LEVEL = 120.dp

/** How long the buttons stay in the way of a radar that plays, in milliseconds. */
private const val PATIENCE = 4000L

/** The radar, out to the round edge. Touching the map puts the buttons away or brings them back, holding it asks what is there, and the crown zooms. */
@Composable
internal fun RadarPage(app: AppModel, ways: Ways) {
    val model = app.radar
    val prefs = LocalPrefs.current.radar
    val units = LocalUnits.current
    val tones = radarTones()
    val colors = mapColors(prefs.map)
    LaunchedEffect(prefs, units, tones, colors) { model.setup(RadarModel.Setup(prefs, units, app.zone, tones, colors)) }
    LifecycleStartEffect(model) {
        model.show(true)
        onStopOrDispose { model.show(false) }
    }
    // Whoever is back from the page about a point is done with it.
    LifecycleResumeEffect(model) { model.dismiss(); onPauseOrDispose { } }

    val state by model.engine.state.collectAsStateWithLifecycle()
    val overlays by model.feed.state.collectAsStateWithLifecycle()
    val data by app.weather.state.collectAsStateWithLifecycle()
    val now = rememberNow(app.clock)
    var bare by rememberSaveable { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }
    DisposableEffect(model, ways) {
        model.map.onTap = { bare = !bare; touches++ }
        model.map.onHold = { model.ask(it); if (model.tapped != null) ways.there() }
        onDispose { model.map.onTap = {}; model.map.onHold = {} }
    }
    val explored = LocalContext.current.let { c -> remember(c) { c.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true } }
    LaunchedEffect(state.playing, bare, touches) { if (state.playing && !bare && !explored) { delay(PATIENCE); bare = true } }

    val (time, sub) = SlotWords.of(state, now, units, app.zone, brief = true)
    val level = with(LocalDensity.current) { LEVEL.toPx() }
    val place = data.current
    ScreenScaffold(
        Modifier.onRotaryScrollEvent { model.map.zoom(it.verticalScrollPixels / level.toDouble(), animated = false); true }.requestFocusOnHierarchyActive().focusable(),
        timeText = { PictureTime(time.withoutHalf(), sub, state.slot?.ahead == true) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            LocalMapHost.current?.Map(model.map, true, Modifier.fillMaxSize())
            overlays.wind?.takeIf { Overlay.WIND in prefs.overlays }?.let { WindLayer(it, model.map, if (colors.dark) Color.White else Color(0xFF1B2B3A), decorativeMotion(), Modifier.fillMaxSize()) }
            // A touch that begins here never gets to the map, which would keep it, so that a swipe goes back.
            Box(Modifier.width(EDGE).fillMaxHeight().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
            val strip = remember(state.edition, place) { place?.let { model.engine.along(it.at) }.orEmpty() }
            val at = model.engine.at.collectAsStateWithLifecycle()
            TimeRing(state, at::value, strip, "$time, $sub", model.engine::seek, { model.engine.scrub(it); touches++ }, model.engine::release, Modifier.fillMaxSize())
            // The buttons follow the ring; the one in the middle is the one to play.
            val away = maxWidth / 2 - RING - PLAY / 2
            val spread = 2 * asin((PLAY / 2 + TOOL / 2 + 5.dp) / 2 / away) * 180 / PI.toFloat()
            Over(!bare, 90f, away) {
                FilledIconButton({ if (state.playing) model.engine.pause() else model.engine.play() }, Modifier.size(PLAY), enabled = state.slots.size > 1) {
                    if (state.playing) Icon(Icons.Rounded.Pause, "Pause", Modifier.size(28.dp)) else Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(28.dp))
                }
            }
            if (place != null) Over(!bare, 90f + spread, away) { Tool(Icons.Rounded.Place, "Back to ${place.name}") { model.go(place) } }
            Over(!bare, 90f - spread, away) { Tool(Icons.Rounded.Layers, "Layers", ways::layers) }
        }
    }
}

/** How close to the left edge a swipe has to begin to leave the map instead of moving it. */
private val EDGE = 24.dp
private val PLAY = 52.dp
private val TOOL = 42.dp

@Composable
private fun Tool(icon: ImageVector, name: String, onClick: () -> Unit) = FilledTonalIconButton(onClick, Modifier.size(TOOL)) { Icon(icon, name, Modifier.size(22.dp)) }

/** Something [away] from the middle of the screen; 0 [degrees] is on the right and 90 below. */
@Composable
private fun BoxScope.Over(shown: Boolean, degrees: Float, away: Dp, content: @Composable () -> Unit) {
    val a = degrees * PI.toFloat() / 180
    AnimatedVisibility(shown, Modifier.align(Alignment.Center).offset(away * cos(a), away * sin(a)), enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f), label = "button") { content() }
}

/** When the picture on show is from, along the upper edge, where watches have the time. */
@Composable
private fun PictureTime(time: String, sub: String, ahead: Boolean) {
    val source = remember(time) { object : TimeSource { @Composable override fun currentTime() = time } }
    val scheme = MaterialTheme.colorScheme
    val large = MaterialTheme.typography.arcMedium.copy(color = scheme.onBackground)
    val small = CurvedTextStyle(MaterialTheme.typography.bodySmall).copy(color = if (ahead) scheme.tertiary else scheme.onSurfaceVariant)
    TimeText(maxSweepAngle = 140f, timeSource = source) {
        curvedText(it, style = large)
        if (sub.isNotEmpty()) {
            timeTextSeparator()
            curvedText(sub, style = small)
        }
    }
}

/** The room the timeline takes at the edge. */
private val RING = 24.dp

/** Where the timeline starts, at the lower left, and how far it goes, against the clock. */
private const val START = 140f
private const val SWEEP = 100f

/** The hit area of the timeline: the ring where it is, and a little to either end. */
private val RingShape = GenericShape { size, _ ->
    val spare = 8f
    val inner = size.minDimension * 0.13f
    arcTo(Rect(Offset.Zero, size), START + spare, -(SWEEP + 2 * spare), true)
    arcTo(Rect(inner, inner, size.width - inner, size.height - inner), START - SWEEP - spare, SWEEP + 2 * spare, false)
    close()
}

/**
 * The pictures of the loop along the lower edge, to run a finger along, also from one to the next: [at] is where the
 * loop is by now. What was measured has a solid ground, what is forecast a lighter one, and [strip] is what each
 * picture has at the chosen place.
 */
@Composable
private fun TimeRing(state: LoopState, at: () -> Float, strip: List<Int>, says: String, onSeek: (Int) -> Unit, onScrub: (Float) -> Unit, onRelease: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tick = rememberTick()
    val count = state.slots.size
    val index by rememberUpdatedState(state.index)
    val scrub by rememberUpdatedState(onScrub)
    val release by rememberUpdatedState(onRelease)
    var held by remember { mutableStateOf(false) }
    val grown by animateFloatAsState(if (held) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "held")
    val loaded by animateFloatAsState(if (count == 0) 0f else 1f, MaterialTheme.motionScheme.slowEffectsSpec(), label = "there")
    Canvas(
        // Only from here is no swipe to go back: Wear OS 6 looks out for one by itself, and has to get it everywhere else.
        modifier.clip(RingShape).systemGestureExclusion { c -> c.size.let { Rect(0f, it.height * 0.69f, it.width.toFloat(), it.height.toFloat()) } }
            .semantics {
                contentDescription = "Radar pictures"
                stateDescription = says
                progressBarRangeInfo = ProgressBarRangeInfo(state.index.toFloat(), 0f..(count - 1).coerceAtLeast(1).toFloat(), (count - 2).coerceAtLeast(0))
                setProgress { onSeek(it.roundToInt()); true }
            }
            .pointerInput(count) {
                if (count < 2) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var last = index
                    fun go(p: Offset) {
                        val degrees = atan2(p.y - size.height / 2f, p.x - size.width / 2f) * 180 / PI.toFloat()
                        // Beyond either end is still that end; the angles jump on the left.
                        val to = (START - if (degrees < -90) degrees + 360 else degrees) / SWEEP * count
                        // It can be felt when another picture is the nearest.
                        to.toInt().coerceIn(0, count - 1).let { if (it != last) { last = it; tick() } }
                        scrub(to - 0.5f)
                    }
                    held = true
                    // It is over when the finger goes, and when there are more or fewer pictures.
                    try {
                        go(down.position)
                        drag(down.id) { it.consume(); go(it.position) }
                    } finally {
                        held = false
                        release()
                    }
                }
            },
    ) {
        val thick = 9.dp.toPx() + 3.dp.toPx() * grown
        val mid = size.minDimension / 2 - 6.dp.toPx() - 4.5.dp.toPx()
        // The ground, which also keeps it legible on a bright map.
        ring(mid, START + 1.5f, -(SWEEP + 3f), scheme.background.copy(alpha = 0.7f), thick + 8.dp.toPx(), StrokeCap.Round)
        if (count == 0) { ring(mid, START, -SWEEP, scheme.surfaceContainerHigh, thick, StrokeCap.Round); return@Canvas }
        val cell = SWEEP / count
        val split = if (state.newest in 0 until count - 1) state.newest + 1 else count
        val gap = if (split < count) 1.2f else 0f
        ring(mid, START, -(split * cell - gap), scheme.surfaceContainerHigh.copy(alpha = loaded), thick, StrokeCap.Butt)
        if (split < count) ring(mid, START - split * cell - gap, -((count - split) * cell - gap), scheme.secondaryContainer.copy(alpha = 0.75f * loaded), thick, StrokeCap.Butt)
        for (i in 0 until count) {
            val what = strip.getOrElse(i) { 0 }
            val from = START - i * cell - if (i == split) gap else 0f
            val wide = cell - (if (i == split || i == split - 1) gap else 0f) + 0.3f
            if (what != 0) ring(mid, from, -wide, Color(what), thick, StrokeCap.Butt)
            else if (i !in state.loaded) ring(mid, from, -wide, scheme.background.copy(alpha = 0.55f), thick, StrokeCap.Butt)
        }
        // The handle: a bar across, with a gap around it, as on Material's sliders. It grows under the finger.
        val angle = START - (at() + 0.5f) * cell
        ring(mid, angle + 2.6f, -5.2f, scheme.background, thick + 1, StrokeCap.Butt)
        val a = angle * PI.toFloat() / 180
        val half = 9.dp.toPx() + 3.dp.toPx() * grown
        val spoke = Offset(cos(a), sin(a))
        drawLine(scheme.primary, center + spoke * (mid - half), center + spoke * minOf(mid + half, size.minDimension / 2 - 3.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.ring(radius: Float, from: Float, sweep: Float, color: Color, thick: Float, cap: StrokeCap) =
    drawArc(color, from, sweep, false, center - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(thick, cap = cap))
