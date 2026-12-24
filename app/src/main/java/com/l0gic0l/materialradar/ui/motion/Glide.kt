package com.l0gic0l.materialradar.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Numbers that can travel to new ones. They are doubles, as a graph zoomed in a million times needs
 * more digits than Compose's own animations carry.
 */
@Stable
class Glide(start: List<Double>) {
    private var from = start

    /** Where the numbers are, or are going. */
    var target by mutableStateOf(start)
        private set
    private val progress = Animatable(1f)

    /** The numbers at this moment. */
    val now: List<Double>
        get() {
            val p = progress.value
            return if (p == 1f || from.size != target.size) target else List(target.size) { from[it] + (target[it] - from[it]) * p }
        }

    /** Is there at once, as under a finger. */
    fun jump(to: List<Double>) {
        from = to
        target = to
    }

    /** Travels there from wherever the numbers are now. */
    suspend fun glide(to: List<Double>, spec: AnimationSpec<Float>) {
        val start = now
        progress.snapTo(0f)
        from = start
        target = to
        progress.animateTo(1f, spec)
    }
}
