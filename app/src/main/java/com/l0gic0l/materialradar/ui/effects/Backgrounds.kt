@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.effects

import androidx.compose.foundation.Canvas
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.graphics.shapes.Morph
import com.l0gic0l.materialradar.data.Backdrop
import com.l0gic0l.materialradar.ui.expressive.morphPath
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberSeconds
import com.l0gic0l.materialradar.ui.theme.tuned
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What drifts behind a page. The sparks need [particles]; the other backgrounds draw
 * themselves from the time alone, and hold still when decoration may not move.
 */
@Composable
fun PageBackdrop(kind: Backdrop, particles: ParticleState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val moving = decorativeMotion()
    val colours = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    when (kind) {
        Backdrop.NONE -> {}
        Backdrop.SPARKS -> if (moving) ParticleField(particles, colours, modifier)
        Backdrop.SHAPES -> ShapesBackdrop(colours, moving, modifier)
        Backdrop.WAVES -> WavesBackdrop(colours, moving, modifier)
        // Neighbors on the color wheel: opposite ones would mix to brown where they meet.
        Backdrop.GLOW -> GlowBackdrop(listOf(scheme.primary, scheme.primary.tuned(48f), scheme.primary.tuned(-48f)), moving, modifier)
    }
}

/** Where a drifting shape sits and how it moves, as fractions of the screen. */
private class Drifter(val x: Float, val y: Float, val size: Float, val turn: Float, val colour: Int, val morph: Morph, val phase: Float)

/** Large, faint Material shapes that turn slowly and change into one another. */
@Composable
private fun ShapesBackdrop(colours: List<Color>, moving: Boolean, modifier: Modifier) {
    val seconds = rememberSeconds(moving)
    val drifters = remember {
        val s = MaterialShapes
        listOf(
            Drifter(0.12f, 0.10f, 0.46f, 6f, 0, Morph(s.Cookie9Sided, s.Sunny), 0f),
            Drifter(0.92f, 0.22f, 0.40f, -8f, 1, Morph(s.Flower, s.Cookie6Sided), 1.3f),
            Drifter(0.30f, 0.46f, 0.30f, 9f, 2, Morph(s.Clover4Leaf, s.Cookie7Sided), 2.1f),
            Drifter(0.85f, 0.62f, 0.52f, 5f, 0, Morph(s.SoftBurst, s.Cookie12Sided), 3.4f),
            Drifter(0.10f, 0.82f, 0.44f, -6f, 1, Morph(s.Cookie4Sided, s.Clover8Leaf), 4.2f),
            Drifter(0.70f, 0.97f, 0.34f, 7f, 2, Morph(s.Pentagon, s.Flower), 5.5f),
        )
    }
    Canvas(modifier) {
        val t = seconds.floatValue
        val unit = minOf(size.width, size.height)
        for (d in drifters) {
            val side = d.size * unit
            val x = d.x * size.width + sin(t * 0.11f + d.phase) * unit * 0.05f
            val y = d.y * size.height + cos(t * 0.09f + d.phase) * unit * 0.05f
            // Morphs there and back, resting a while at each end.
            val progress = smooth(0.5f + 0.75f * sin(t * 0.35f + d.phase))
            val path = morphPath(d.morph, progress, Size(side, side), d.phase * 40f + t * d.turn, x - side / 2, y - side / 2)
            drawPath(path, colours[d.colour], alpha = 0.10f)
        }
    }
}

private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Three translucent waves rolling along the lower part of the screen. */
@Composable
private fun WavesBackdrop(colours: List<Color>, moving: Boolean, modifier: Modifier) {
    val seconds = rememberSeconds(moving)
    Canvas(modifier) {
        val t = seconds.floatValue
        for (i in 0..2) {
            val base = size.height * (0.58f + 0.13f * i)
            val height = size.height * (0.035f + 0.008f * i)
            val length = size.width * (1.1f + 0.35f * i)
            val shift = t * (0.35f + 0.13f * i) * (if (i == 1) -1 else 1) + i * 2f
            val path = Path().apply {
                moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width + 8f) {
                    val a = 2 * PI.toFloat() * x / length + shift
                    lineTo(x, base + height * (sin(a) + 0.35f * sin(2.3f * a + i)))
                    x += 8f
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, colours[i], alpha = 0.10f)
        }
    }
}

/** Soft pools of the theme's colours that wander about, like an aurora. */
@Composable
private fun GlowBackdrop(colours: List<Color>, moving: Boolean, modifier: Modifier) {
    val seconds = rememberSeconds(moving)
    // The same tint reads much stronger on a dark background.
    val strength = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.20f else 0.24f
    Canvas(modifier) {
        val t = seconds.floatValue
        for (i in 0..4) {
            val c = colours[i % 3]
            val radius = maxOf(size.width, size.height) * (0.34f + 0.05f * (i % 3))
            val centre = Offset(
                size.width * (0.5f + 0.48f * sin(t * (0.10f + 0.021f * i) + i * 2.4f)),
                size.height * (0.5f + 0.46f * cos(t * (0.08f + 0.017f * i) + i * 1.7f)),
            )
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = strength), c.copy(alpha = 0f)), centre, radius), radius, centre)
        }
    }
}
