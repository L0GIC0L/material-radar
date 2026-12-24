@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.radar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialradar.radar.LegendBar
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.ui.expressive.RollingText
import com.l0gic0l.materialradar.ui.expressive.fitted
import com.l0gic0l.materialradar.ui.expressive.rememberMorphingShape
import com.l0gic0l.materialradar.ui.motion.pressScale
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * Play, the time of the picture on show, and a strip to run a finger along, also from one picture to the next: [at] is
 * where the loop is by now. [strip] is what each picture has at the chosen place.
 */
@Composable
internal fun Timeline(
    state: LoopState,
    at: () -> Float,
    strip: List<Int>,
    now: Instant,
    zone: ZoneId,
    onPlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onScrub: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val units = LocalUnits.current
    val (time, sub) = SlotWords.of(state, now, units, zone)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayButton(state.playing, state.slots.size > 1, onPlay)
            BoxWithConstraints(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp)) {
                val large = fitted(MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), constraints.maxWidth, time, units.time(LONG))
                val small = fitted(MaterialTheme.typography.labelLarge, constraints.maxWidth, sub, "Forecast, in 45 min", "Forecast, in 17½ h")
                Column {
                    // While it plays the digits would only be a blur of rolling numbers.
                    if (state.playing) Text(time, style = large, maxLines = 1) else RollingText(time, style = large)
                    Text(sub, style = small, color = if (state.slot?.ahead == true) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            IconButton({ onSeek(state.index - 1) }, enabled = state.index > 0) { Icon(Icons.Rounded.ChevronLeft, "Earlier picture") }
            IconButton({ onSeek(state.index + 1) }, enabled = state.index < state.slots.lastIndex) { Icon(Icons.Rounded.ChevronRight, "Later picture") }
        }
        Scrubber(state, at, strip, zone, "$time, $sub", onSeek, onScrub, onRelease, Modifier.padding(top = 6.dp))
    }
}

/** No time of day takes more room. */
private val LONG = ZonedDateTime.of(2000, 1, 1, 0, 48, 0, 0, ZoneOffset.UTC)

/** A circle while it rests, a cookie while it plays. */
@Composable
internal fun PlayButton(playing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val pop = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    Surface(
        onClick = onClick, enabled = enabled, interactionSource = press, color = scheme.primary, contentColor = scheme.onPrimary,
        shape = rememberMorphingShape(if (playing) MaterialShapes.Cookie9Sided else MaterialShapes.Circle, turn = 90f), modifier = Modifier.size(56.dp).pressScale(press, 0.88f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(playing, transitionSpec = { (scaleIn(pop, 0.4f) + fadeIn()) togetherWith (scaleOut(pop, 0.4f) + fadeOut()) }, label = "play") { on ->
                Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Pause" else "Play", Modifier.size(30.dp))
            }
        }
    }
}

/**
 * The pictures of the loop side by side. What was measured has a solid ground, what is forecast a lighter one;
 * a picture that is still being fetched is pale.
 */
@Composable
private fun Scrubber(state: LoopState, at: () -> Float, strip: List<Int>, zone: ZoneId, says: String, onSeek: (Int) -> Unit, onScrub: (Float) -> Unit, onRelease: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val units = LocalUnits.current
    val tick = rememberTick()
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelMedium
    val slots = state.slots
    val count = slots.size
    val index by rememberUpdatedState(state.index)
    val scrub by rememberUpdatedState(onScrub)
    val release by rememberUpdatedState(onRelease)
    var held by remember { mutableStateOf(false) }
    val tall by animateFloatAsState(if (held) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "held")
    BoxWithConstraints(
        modifier.fillMaxWidth().height(58.dp)
            .semantics {
                contentDescription = "Time of the picture"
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
                    fun go(x: Float) {
                        val to = x / size.width * count
                        // It can be felt when another picture is the nearest.
                        to.toInt().coerceIn(0, count - 1).let { if (it != last) { last = it; tick() } }
                        scrub(to - 0.5f)
                    }
                    held = true
                    // It is over when the finger goes, when something this lies in takes it to scroll, and when there are more or fewer pictures.
                    try {
                        go(down.position.x)
                        awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); go(change.position.x) }?.let { start ->
                            horizontalDrag(start.id) { it.consume(); go(it.position.x) }
                        }
                    } finally {
                        held = false
                        release()
                    }
                }
            },
    ) {
        val most = (maxWidth / 64.dp).toInt().coerceAtLeast(2)
        val ticks = remember(slots, state.newest, units, most) { SlotWords.ticks(slots, state.newest, units, zone, most, live = state.mode !is Mode.Past) }
        Canvas(Modifier.fillMaxWidth().height(58.dp)) {
            if (count == 0) {
                drawRoundRect(scheme.surfaceContainerHighest, Offset(0f, 10.dp.toPx()), Size(size.width, 20.dp.toPx()), CornerRadius(10.dp.toPx()))
                return@Canvas
            }
            val cell = size.width / count
            val top = 10.dp.toPx()
            val high = 20.dp.toPx()
            val split = if (state.newest in 0 until count - 1) (state.newest + 1) * cell else size.width
            val gap = 2.dp.toPx()
            val round = CornerRadius(10.dp.toPx())
            val inner = CornerRadius(3.dp.toPx())
            fun part(from: Float, to: Float, first: Boolean, last: Boolean, color: Color, ahead: Boolean) {
                val shape = Path().apply { addRoundRect(RoundRect(Rect(from, top, to, top + high), if (first) round else inner, if (last) round else inner, if (last) round else inner, if (first) round else inner)) }
                clipPath(shape) {
                    drawRect(color, Offset(from, top), Size(to - from, high))
                    for (i in slots.indices) {
                        if (slots[i].ahead != ahead && split < size.width) continue
                        val there = i in state.loaded
                        val what = strip.getOrElse(i) { 0 }
                        if (what != 0) drawRect(Color(what), Offset(i * cell - 0.5f, top), Size(cell + 1f, high))
                        else if (!there) drawRect(scheme.surface.copy(alpha = 0.6f), Offset(i * cell, top), Size(cell, high))
                    }
                }
            }
            val past = scheme.surfaceContainerHighest
            if (split < size.width) {
                part(0f, split - gap / 2, true, false, past, false)
                part(split + gap / 2, size.width, false, true, scheme.secondaryContainer.copy(alpha = 0.7f), true)
            } else {
                part(0f, size.width, true, true, past, false)
            }
            for ((i, name) in ticks) {
                val x = (i + 0.5f) * cell
                val now = i == state.newest && name == "Now"
                val text = texts.measure(name, small.copy(color = if (now) scheme.primary else scheme.onSurfaceVariant, fontWeight = if (now) FontWeight.Bold else FontWeight.Medium))
                drawLine(if (now) scheme.primary else scheme.outlineVariant, Offset(x, top + high + 3.dp.toPx()), Offset(x, top + high + 7.dp.toPx()), 1.5.dp.toPx())
                drawText(text, topLeft = Offset((x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), top + high + 9.dp.toPx()))
            }
            // The handle: a bar with a gap around it, as on Material's sliders. It grows under the finger.
            val x = (at() + 0.5f) * cell
            val w = 4.dp.toPx()
            val h = high + 12.dp.toPx() + tall * 6.dp.toPx()
            val y = top + high / 2 - h / 2
            drawRoundRect(scheme.surfaceContainer, Offset(x - w / 2 - 3.dp.toPx(), top - 1), Size(w + 6.dp.toPx(), high + 2), CornerRadius(2.dp.toPx()))
            drawRoundRect(scheme.primary, Offset(x - w / 2, y), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** What the colors stand for. */
@Composable
internal fun LegendRow(bars: List<LegendBar>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (bar in bars) {
            val single = bar.ticks.isNotEmpty()
            // The longer a name, the longer its bar, and with large letters it rather gets smaller than loses some.
            Column(Modifier.weight(bar.name.length.coerceAtLeast(9).toFloat())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (single) Text(bar.name, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                    Canvas(Modifier.weight(1f).height(8.dp)) {
                        drawRoundRect(Brush.horizontalGradient(bar.colors.map { Color(it) }), cornerRadius = CornerRadius(4.dp.toPx()))
                    }
                }
                if (single) {
                    TickRow(bar)
                } else {
                    val style = MaterialTheme.typography.labelMedium
                    Text(bar.name, style = style, autoSize = TextAutoSize.StepBased(8.sp, style.fontSize, 0.25.sp), color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun TickRow(bar: LegendBar) {
    val texts = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.fillMaxWidth().height(17.dp).semantics { contentDescription = bar.ticks.joinToString(", ") { it.second } + " " + bar.name }) {
        val name = texts.measure(bar.name, style).size.width + 8.dp.toPx()
        for ((at, label) in bar.ticks) {
            val t = texts.measure(label, style)
            drawText(t, topLeft = Offset((name + at * (size.width - name) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), 1.dp.toPx()))
        }
    }
}

/** The ground everything over the map stands on. */
@Composable
internal fun MapCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier, shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f), contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 4.dp, content = content)
}
