package com.l0gic0l.materialradar.map

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.l0gic0l.materialradar.radar.WindField

/** The wind as moving specks over the map. Without [moving] they stand still, with their trails to show where it blows. */
@Composable
fun WindLayer(field: WindField, state: MapState, color: Color, moving: Boolean, modifier: Modifier = Modifier) {
    val drift = remember { Drift(420) }
    val wind by rememberUpdatedState(field)
    var frame by remember { mutableLongStateOf(0L) }
    if (moving) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) withInfiniteAnimationFrameNanos { now ->
                val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                state.size?.let { drift.step(wind, state.eye, it.width.value, it.height.value, seconds) }
                frame = now
            }
        }
    } else {
        LaunchedEffect(field, state.eye) {
            state.size?.let { s -> repeat(50) { drift.step(field, state.eye, s.width.value, s.height.value, 0.03f) } }
            frame++
        }
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    Canvas(modifier) {
        // Reading it here redraws, but does not compose anything again.
        if (frame < 0) return@Canvas
        val base = color.toArgb()
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            c.save()
            c.scale(density, density)
            drift.trails(state.eye, size.width / density, size.height / density) { age, lines, count ->
                val fresh = 1f - age / Drift.TRAIL.toFloat()
                paint.color = base
                paint.alpha = (fresh * 210).toInt()
                paint.strokeWidth = 0.8f + fresh * 0.9f
                c.drawLines(lines, 0, count, paint)
            }
            c.restore()
        }
    }
}
