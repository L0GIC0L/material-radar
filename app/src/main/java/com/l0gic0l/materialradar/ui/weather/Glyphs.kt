@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberSeconds
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The colors of the weather symbols. With [line] they are outlines. */
@Immutable
data class GlyphColors(val sun: Color, val glow: Color, val moon: Color, val cloud: Color, val shade: Color, val rain: Color, val snow: Color, val bolt: Color, val line: Boolean = false) {
    companion object {
        fun of(style: IconStyle, s: ColorScheme, dark: Boolean): GlyphColors = when (style) {
            IconStyle.COLORFUL -> {
                // Leaning a little towards the theme, so that they belong to it.
                fun Color.near() = lerp(this, s.primary, 0.12f)
                if (dark) GlyphColors(
                    sun = Color(0xFFFFC23D), glow = Color(0xFFFFE08A), moon = Color(0xFFD9DEFF).near(), cloud = Color(0xFFDCE3EE).near(), shade = Color(0xFF9AA8BD).near(),
                    rain = Color(0xFF6FB6FF).near(), snow = Color(0xFFBFE4FF), bolt = Color(0xFFFFCB45),
                ) else GlyphColors(
                    sun = Color(0xFFF7A200), glow = Color(0xFFFFC645), moon = Color(0xFF6D7BC4).near(), cloud = Color(0xFFA5B4C8).near(), shade = Color(0xFF7488A3).near(),
                    rain = Color(0xFF2C7FE0).near(), snow = Color(0xFF4FA3E8).near(), bolt = Color(0xFFEE9500),
                )
            }
            IconStyle.THEME -> GlyphColors(s.primary, s.primaryContainer, s.primary, lerp(s.secondary, s.surface, 0.35f), s.secondary, s.primary, s.primary, s.tertiary)
            IconStyle.LINE -> GlyphColors(s.onSurface, s.onSurface, s.onSurface, s.onSurface, s.onSurface, s.onSurface, s.onSurface, s.onSurface, line = true)
        }
    }
}

@Composable
fun glyphColors(): GlyphColors {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    val style = LocalPrefs.current.icons
    return remember(style, scheme, dark) { GlyphColors.of(style, scheme, dark) }
}

/** The symbol of the weather with that [code]. A [moving] one turns, falls and flashes. */
@Composable
fun WeatherIcon(code: Int, day: Boolean, modifier: Modifier = Modifier, size: Dp = 32.dp, moving: Boolean = false, named: Boolean = true, colors: GlyphColors = glyphColors()) {
    val condition = Condition.of(code)
    val seconds = rememberSeconds(moving && decorativeMotion())
    val label = condition.label(day)
    Canvas(modifier.size(size).then(if (named) Modifier.semantics { contentDescription = label; role = Role.Image } else Modifier)) { weather(condition, day, colors, seconds.floatValue) }
}

/** The same as a picture, for widgets and notifications. */
fun weatherPicture(code: Int, day: Boolean, colors: GlyphColors, pixels: Int): ImageBitmap {
    val out = ImageBitmap(pixels, pixels)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, ComposeCanvas(out), Size(pixels.toFloat(), pixels.toFloat())) { weather(Condition.of(code), day, colors, 0f) }
    return out
}

private const val GRID = 24f

/** Everything below is laid out on a square of 24. */
internal fun DrawScope.weather(c: Condition, day: Boolean, colors: GlyphColors, t: Float) {
    val scale = size.minDimension / GRID
    withTransform({ scale(scale, scale, Offset.Zero) }) {
        when (c.sky) {
            Sky.CLEAR -> star(day, 12f, 12f, 8.4f, colors, t)
            Sky.MOSTLY_CLEAR -> { behind(day, 10.8f, 10.6f, 7.3f, 0.62f, 8.6f, 9.6f, colors, t); cloud(8.6f, 9.6f, 0.62f, colors, t, front = true) }
            Sky.PARTLY_CLOUDY -> { behind(day, 14.6f, 8.6f, 6f, 0.86f, 0.4f, 3.9f, colors, t); cloud(0.4f, 3.9f, 0.86f, colors, t, front = true) }
            Sky.CLOUDY -> {
                if (!colors.line) cloud(7.4f, 0.6f, 0.68f, colors, t + 9, front = false)
                cloud(0.2f, 2.6f, 0.94f, colors, t, front = true)
            }
            Sky.FOG -> {
                cloud(1.4f, -2.2f, 0.88f, colors, t, front = true)
                for (i in 0..2) {
                    val sway = 0.9f * sin(t * 0.9f + i * 1.7f)
                    val y = 16.8f + i * 2.6f
                    val inset = if (i == 1) 3.2f else 5.4f
                    drawLine(colors.shade, Offset(inset + sway, y), Offset(GRID - inset + sway, y), 1.5f, StrokeCap.Round)
                }
            }
            else -> {
                cloud(1.2f, -2f, 0.9f, colors, t, front = true)
                val n = when (c.strength) { 1 -> 2; 2 -> 3; else -> 4 }
                val left = 12f - (n - 1) * 1.9f
                for (i in 0 until n) {
                    val x = left + i * 3.8f
                    // Falling, one after the other, and fading out below.
                    val p = if (t == 0f) 0f else (t * 1.3f + i * 0.37f) % 1f
                    val y = 17.4f + (if (t == 0f) (i % 2) * 1.3f else p * 3.4f - 0.8f)
                    val seen = if (t == 0f) 1f else (sin(p * PI.toFloat()) * 1.6f).coerceIn(0f, 1f)
                    when (c.sky) {
                        Sky.SNOW -> flake(x, y + 1.4f, 1.55f, colors.snow, seen, t * 40f + i * 30)
                        Sky.FREEZING_RAIN -> if (i % 2 == 1) flake(x, y + 1.2f, 1.5f, colors.snow, seen, 0f) else drop(x, y, 3.2f, colors.rain, seen)
                        Sky.DRIZZLE -> drop(x, y + 0.6f, 1.2f, colors.rain, seen)
                        Sky.THUNDER -> if (i != n / 2) { if (c.hail && i == 0) drawCircle(colors.snow, 1.1f, Offset(x, y + 1.8f), alpha = seen) else drop(x + if (i < n / 2) -1.2f else 1.6f, y, 2.8f, colors.rain, seen) }
                        else -> drop(x, y, if (c.strength == 3) 4f else 3.2f, colors.rain, seen)
                    }
                }
                if (c.sky == Sky.THUNDER) bolt(colors, t)
            }
        }
    }
}

private fun DrawScope.drop(x: Float, y: Float, length: Float, color: Color, alpha: Float) = drawLine(color, Offset(x + 0.5f, y), Offset(x + 0.5f - length * 0.34f, y + length), 1.6f, StrokeCap.Round, alpha = alpha)

private fun DrawScope.flake(x: Float, y: Float, r: Float, color: Color, alpha: Float, turn: Float) {
    for (k in 0..2) {
        val a = Math.toRadians(turn + k * 60.0)
        val d = Offset(r * cos(a).toFloat(), r * sin(a).toFloat())
        drawLine(color, Offset(x, y) - d, Offset(x, y) + d, 0.85f, StrokeCap.Round, alpha = alpha)
    }
}

private fun DrawScope.bolt(colors: GlyphColors, t: Float) {
    // Two quick flashes every few seconds.
    val phase = t % 3.4f
    val lit = if (t == 0f || phase > 0.5f) 1f else if (phase < 0.12f || phase in 0.2f..0.3f) 0.25f else 1f
    drawPath(BOLT, colors.bolt, alpha = lit)
}

/** The sun or the moon behind a cloud: with outlines only the part that is not covered is drawn. */
private fun DrawScope.behind(day: Boolean, x: Float, y: Float, r: Float, scale: Float, cx: Float, cy: Float, colors: GlyphColors, t: Float) {
    if (!colors.line) return star(day, x, y, r, colors, t)
    clipPath(placed(cx, cy, scale), ClipOp.Difference) { star(day, x, y, r, colors, t) }
}

private fun DrawScope.star(day: Boolean, x: Float, y: Float, r: Float, colors: GlyphColors, t: Float) {
    if (day) {
        if (colors.line) {
            drawCircle(colors.sun, r * 0.48f, Offset(x, y), style = Stroke(STROKE))
            rotate(t * 8f, Offset(x, y)) {
                for (k in 0 until 8) {
                    val a = k * PI.toFloat() / 4
                    drawLine(colors.sun, Offset(x + cos(a) * r * 0.78f, y + sin(a) * r * 0.78f), Offset(x + cos(a) * r, y + sin(a) * r), STROKE, StrokeCap.Round)
                }
            }
        } else {
            rotate(t * 8f, Offset(x, y)) { translate(x - r * 1.16f, y - r * 1.16f) { withTransform({ scale(r * 2.32f, r * 2.32f, Offset.Zero) }) { drawPath(SUN, colors.sun) } } }
            drawCircle(colors.glow, r * 0.62f, Offset(x, y))
        }
        return
    }
    val moon = Path().apply {
        val disc = Path().apply { addOval(Rect(Offset(x, y), r * 0.92f)) }
        val shadow = Path().apply { addOval(Rect(Offset(x + r * 0.46f, y - r * 0.36f), r * 0.78f)) }
        op(disc, shadow, PathOperation.Difference)
    }
    if (colors.line) drawPath(moon, colors.moon, style = Stroke(STROKE, join = StrokeJoin.Round)) else drawPath(moon, colors.moon)
    for ((k, s) in listOf(Offset(0.42f, -0.42f), Offset(0.82f, 0.06f)).withIndex()) {
        val twinkle = if (t == 0f) 1f else 0.55f + 0.45f * sin(t * 2f + k * 2.4f)
        val o = Offset(x + s.x * r, y + s.y * r)
        val w = r * (if (k == 0) 0.17f else 0.12f)
        drawPath(Path().apply { moveTo(o.x, o.y - w); quadraticTo(o.x, o.y, o.x + w, o.y); quadraticTo(o.x, o.y, o.x, o.y + w); quadraticTo(o.x, o.y, o.x - w, o.y); quadraticTo(o.x, o.y, o.x, o.y - w); close() }, colors.moon, alpha = twinkle)
    }
}

private fun placed(x: Float, y: Float, scale: Float): Path = Path().apply {
    addPath(CLOUD)
    transform(Matrix().apply { translate(x, y); scale(scale, scale) })
}

/** A cloud with its corner at [x], [y]; the one in [front] is the lighter one. */
private fun DrawScope.cloud(x: Float, y: Float, scale: Float, colors: GlyphColors, t: Float, front: Boolean) {
    val sway = if (t == 0f) 0f else 0.45f * sin(t * 0.8f)
    val shape = placed(x + sway, y, scale)
    if (colors.line) drawPath(shape, colors.cloud, style = Stroke(STROKE, join = StrokeJoin.Round)) else drawPath(shape, if (front) colors.cloud else colors.shade)
}

private const val STROKE = 1.5f
private val SUN: Path by lazy { Morph(MaterialShapes.Sunny, MaterialShapes.Sunny).toPath(0f) }

/** 23 wide and 16 high, standing on y = 19. */
private val CLOUD: Path by lazy {
    fun disc(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x, y), r)) }
    var all = Path().apply { addRoundRect(RoundRect(Rect(1f, 11.2f, 24f, 19.6f), CornerRadius(4.2f))) }
    for (d in listOf(disc(6.4f, 14f, 5.4f), disc(12.6f, 10.2f, 6.6f), disc(18.8f, 13.9f, 5.2f))) all = Path().apply { op(all, d, PathOperation.Union) }
    all
}

private val BOLT: Path by lazy {
    Path().apply {
        moveTo(13.4f, 12.6f); lineTo(8.7f, 18.4f); lineTo(11.7f, 18.4f); lineTo(10.4f, 23.4f); lineTo(15.6f, 16.6f); lineTo(12.4f, 16.6f); lineTo(14.6f, 12.6f)
        close()
    }
}
