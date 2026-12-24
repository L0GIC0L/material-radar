package com.l0gic0l.materialradar.ui.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.ScreenTransition

/**
 * How screens open and close, as chosen in Settings. The back gesture has transitions of its own;
 * see predictiveBack.
 */
class ScreenMotion {
    internal var kind = ScreenTransition.GROW
    internal lateinit var spatial: FiniteAnimationSpec<Float>
    internal lateinit var slide: FiniteAnimationSpec<IntOffset>
    internal lateinit var fade: FiniteAnimationSpec<Float>

    /** Where the finger last came down, as fractions of the window. */
    private var touch = TransformOrigin.Center

    internal val lastTouch get() = touch

    /** The point each open screen grew out of, so that it shrinks back into it. */
    private val origins = HashMap<String, TransformOrigin>()

    /** The screen that is growing or shrinking, whose corners are rounded on the way. */
    private var moving: String? = null

    fun enter(id: String): EnterTransition {
        origins[id] = touch
        moving = id
        return when (kind) {
            ScreenTransition.GROW -> scaleIn(spatial, 0.3f, touch) + fadeIn(fade)
            ScreenTransition.SLIDE -> slideInHorizontally(slide) { it / 4 } + fadeIn(fade)
            ScreenTransition.RISE -> slideInVertically(slide) { it / 4 } + fadeIn(fade)
            ScreenTransition.FADE -> scaleIn(spatial, 0.94f) + fadeIn(fade)
        }
    }

    /** The screen left behind when [opened] opens over it. */
    fun exit(opened: String): ExitTransition = when (kind) {
        ScreenTransition.GROW -> scaleOut(spatial, 1.1f, originOf(opened)) + fadeOut(fade)
        ScreenTransition.SLIDE -> slideOutHorizontally(slide) { -it / 6 } + fadeOut(fade)
        ScreenTransition.RISE -> slideOutVertically(slide) { -it / 12 } + fadeOut(fade)
        ScreenTransition.FADE -> fadeOut(fade)
    }

    /** The screen that comes back when [closed] closes. */
    fun popEnter(closed: String): EnterTransition = when (kind) {
        ScreenTransition.GROW -> scaleIn(spatial, 1.1f, originOf(closed)) + fadeIn(fade)
        ScreenTransition.SLIDE -> slideInHorizontally(slide) { -it / 6 } + fadeIn(fade)
        ScreenTransition.RISE -> slideInVertically(slide) { -it / 12 } + fadeIn(fade)
        ScreenTransition.FADE -> scaleIn(spatial, 1.04f) + fadeIn(fade)
    }

    fun popExit(id: String): ExitTransition {
        moving = id
        return when (kind) {
            ScreenTransition.GROW -> scaleOut(spatial, 0.3f, originOf(id)) + fadeOut(fade)
            ScreenTransition.SLIDE -> slideOutHorizontally(slide) { it / 4 } + fadeOut(fade)
            ScreenTransition.RISE -> slideOutVertically(slide) { it / 4 } + fadeOut(fade)
            ScreenTransition.FADE -> scaleOut(spatial, 0.94f) + fadeOut(fade)
        }
    }

    /** The back gesture rounds the corners itself. */
    fun gestureStarted() {
        moving = null
    }

    private fun originOf(id: String) = origins[id] ?: TransformOrigin.Center

    internal fun rounds(id: String) = kind == ScreenTransition.GROW && moving == id

    internal fun touched(x: Float, y: Float) {
        touch = TransformOrigin(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
    }
}

@Composable
fun rememberScreenMotion(kind: ScreenTransition): ScreenMotion {
    val scheme = MaterialTheme.motionScheme
    return remember { ScreenMotion() }.also {
        it.kind = kind
        it.spatial = scheme.defaultSpatialSpec()
        it.slide = scheme.defaultSpatialSpec()
        it.fade = scheme.defaultEffectsSpec()
    }
}

/** Notes where the finger comes down, without taking the touch from anything. */
fun Modifier.notesTouch(motion: ScreenMotion): Modifier = pointerInput(motion) {
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
            motion.touched(down.position.x / size.width, down.position.y / size.height)
        }
    }
}

/** Rounds the corners of the screen [id] while it grows out of a tile or shrinks back into it. */
@Composable
fun Modifier.roundedWhileMoving(scope: AnimatedVisibilityScope, motion: ScreenMotion, id: String): Modifier {
    val round by scope.transition.animateFloat({ MaterialTheme.motionScheme.defaultEffectsSpec() }, label = "round") { if (it == EnterExitState.Visible) 0f else 1f }
    return graphicsLayer {
        if (round > 0f && motion.rounds(id)) {
            shape = RoundedCornerShape(64.dp * round)
            clip = true
        }
    }
}
