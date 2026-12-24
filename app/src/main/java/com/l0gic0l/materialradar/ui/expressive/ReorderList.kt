package com.l0gic0l.materialradar.ui.expressive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.l0gic0l.materialradar.ui.motion.rememberTick
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * A stack of rows that is put in order by dragging the handle at the end of each; the others make way with a spring.
 * TalkBack has actions for it instead. [onOrder] gets the new order when a row is let go.
 */
@Composable
fun <T> ReorderList(items: List<T>, id: (T) -> Any, name: (T) -> String, onOrder: (List<T>) -> Unit, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, row: @Composable RowScope.(T) -> Unit) {
    // Its own copy, as many moves of the finger come before the new order has gone round through the settings.
    var order by remember(items) { mutableStateOf(items) }
    var held by remember { mutableStateOf<Any?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onOrder)
    // A larger font gets taller rows.
    val high = with(density) { 40.dp + 28.sp.toDp() }
    val step = with(density) { (high + 2.dp).toPx() }
    fun moved(from: Int, to: Int) = order.toMutableList().apply { add(to, removeAt(from)) }

    Box(modifier.fillMaxWidth().height((high + 2.dp) * items.size)) {
        order.forEachIndexed { i, item ->
            val key = id(item)
            key(key) {
                val lifted = held == key
                val rest = i * step
                val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
                val slide = remember { Animatable(rest) }
                val lift by animateFloatAsState(if (lifted) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "lift")
                LaunchedEffect(rest, lifted) { if (!lifted) slide.animateTo(rest, spring) }
                val at by rememberUpdatedState(i)
                val handle = Modifier.pointerInput(key) {
                    fun drop() {
                        val from = at * step + shift
                        scope.launch { slide.snapTo(from); held = null; shift = 0f }
                        if (order != items) done(order)
                    }
                    detectVerticalDragGestures(onDragStart = { shift = 0f; held = key; tick() }, onDragEnd = ::drop, onDragCancel = ::drop) { change, dy ->
                        change.consume()
                        shift += dy
                        val to = (at + (shift / step).roundToInt()).coerceIn(0, order.lastIndex)
                        if (to != at) { shift -= (to - at) * step; order = moved(at, to); tick() }
                    }
                }
                Surface(
                    shape = stackShape(i, order.size), color = color,
                    modifier = Modifier.zIndex(if (lifted) 1f else 0f).offset { IntOffset(0, (if (lifted) rest + shift else slide.value).roundToInt()) }.height(high).fillMaxWidth()
                        .graphicsLayer { scaleX = 1 + 0.03f * lift; scaleY = scaleX; shadowElevation = 12.dp.toPx() * lift.coerceAtLeast(0f); shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp); clip = lift > 0.01f },
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        row(item)
                        Box(
                            handle.size(56.dp).semantics {
                                contentDescription = "Move ${name(item)}"
                                customActions = listOfNotNull(
                                    if (i > 0) CustomAccessibilityAction("Move up") { done(moved(i, i - 1)); true } else null,
                                    if (i < order.lastIndex) CustomAccessibilityAction("Move down") { done(moved(i, i + 1)); true } else null,
                                )
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.DragHandle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
