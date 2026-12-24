package com.l0gic0l.materialradar.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.Arrival

/**
 * Plays the entrance [kind] when [fresh] is true as this appears; with a new [replay] it plays again.
 * [origin] is the horizontal point it grows from, 1 for something set against the right edge.
 */
@Composable
fun Modifier.reveal(kind: Arrival, fresh: Boolean = true, replay: Any? = Unit, origin: Float = 1f): Modifier {
    if (kind == Arrival.NONE || !decorativeMotion()) return this
    val progress = remember(replay) { Animatable(if (fresh) 0f else 1f) }
    val spec: FiniteAnimationSpec<Float> = when (kind) {
        Arrival.POP -> MaterialTheme.motionScheme.fastSpatialSpec()
        // A wipe that overshoots has nothing to show for it, so it runs on time instead.
        Arrival.WIPE -> tween(420)
        else -> MaterialTheme.motionScheme.defaultSpatialSpec()
    }
    LaunchedEffect(progress) { progress.animateTo(1f, spec) }
    return revealed(kind, origin) { progress.value }
}

/** Something [progress] of the way through its entrance: 0 hidden, 1 in place. A spring may take it past 1. */
private fun Modifier.revealed(kind: Arrival, origin: Float, progress: () -> Float): Modifier = when (kind) {
    Arrival.NONE -> this
    Arrival.WIPE -> drawWithContent {
        val p = progress().coerceIn(0f, 1f)
        if (p >= 1f) drawContent() else clipRect(right = size.width * p) { this@drawWithContent.drawContent() }
    }
    else -> graphicsLayer {
        val p = progress()
        if (p == 1f) return@graphicsLayer
        alpha = (p * 1.6f).coerceIn(0f, 1f)
        when (kind) {
            Arrival.POP -> {
                scaleX = 0.35f + 0.65f * p
                scaleY = scaleX
                transformOrigin = TransformOrigin(origin, 0.5f)
            }
            Arrival.RISE -> translationY = (1f - p) * 64.dp.toPx()
            else -> {
                rotationX = (1f - p) * -100f
                cameraDistance = 14f * density
                transformOrigin = TransformOrigin(origin, 1f)
            }
        }
    }
}
