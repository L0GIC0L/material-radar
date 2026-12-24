@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.data.Now
import com.l0gic0l.materialradar.data.SkyMotion
import com.l0gic0l.materialradar.ui.expressive.morphPath
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberSeconds
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** What stands in the sky of a place at a moment, and what comes out of it. */
@Immutable
data class SkyState(
    val condition: Condition,
    val cloud: Int,
    /** Degrees above the horizon. */
    val altitude: Double,
    /** How far through its day the sun is, or through the night the moon: 0 at its rise, 1 when it sets. */
    val course: Float,
    val moon: Float,
    val south: Boolean,
    /** In m/s; it slants the rain and drives the clouds. */
    val wind: Float,
) {
    companion object {
        fun of(now: Now, at: LatLon, zone: ZoneId, t: Instant): SkyState {
            val sun = SunMoon.sunPosition(t, at.lat, at.lon)
            // From east to west over the south, and north of the equator from left to right.
            val course = if (sun.altitude > -1) (sun.azimuth - 60) / 240 else (((t.epochSecond + at.lon * 240).mod(86400.0) / 3600 + 6).mod(24.0)) / 12
            return SkyState(Condition.of(now.code), now.cloud, sun.altitude, course.toFloat().coerceIn(0f, 1f), SunMoon.moonPhase(t).toFloat(), at.lat < 0, now.wind.toFloat())
        }
    }
}

/** The color of the sky leans towards the theme's, whatever that is. */
private fun lookOf(s: SkyState, scheme: ColorScheme, dark: Boolean) = SkyLook.of(s.condition.sky, s.condition.strength, s.altitude, s.cloud, if (dark) scheme.primaryContainer else scheme.primary)

@Composable
fun skyLook(s: SkyState): SkyLook {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    return remember(s, scheme.primary, scheme.primaryContainer, dark) { lookOf(s, scheme, dark) }
}

private class Speck(r: Random) { val x = r.nextFloat(); val y = r.nextFloat(); val z = r.nextFloat() }

private val specks by lazy { Random(11).let { r -> List(130) { Speck(r) } } }
private val sunny by lazy { Morph(MaterialShapes.Sunny, MaterialShapes.VerySunny) }
private val cloudShapes by lazy { listOf(cloudShape(0), cloudShape(1), cloudShape(2)) }

/** All of a scene that stays the same from one moment to the next, for a picture of [size], which may be cut [round]. */
private class Scene(private val state: SkyState, private val look: SkyLook, private val hill: Color, size: Size, density: Density, private val round: Boolean = false) {
    private val w = size.width
    private val h = size.height

    /** The land takes a fifth of a low picture, and no more than a strip of a high one. */
    private val land = minOf(h * 0.21f, with(density) { LAND.toPx() })
    private val line = h - land * 0.95f
    private val sky = Brush.verticalGradient(0f to look.top, 0.42f to look.middle, 0.68f to look.low, 0.98f to look.horizon, endY = line + 1)
    private val lands = listOf(hillPath(w, h, land, 0f), hillPath(w, h, land * 0.71f, 2.6f), hillPath(w, h, land * 0.31f, 4.4f))
    private val edge = edgePath(w, h, land * 0.3f)

    /** Behind the text on the left the clouds are only a breath. */
    private val cloudInk = Brush.horizontalGradient(0f to look.cloud.copy(alpha = 0.06f), 0.42f to look.cloud.copy(alpha = 0.1f), 0.78f to look.cloud.copy(alpha = 0.9f), 1f to look.cloud.copy(alpha = 0.95f), endX = w)

    /** The scene [t] seconds in, moved aside by [s]; without its sun or moon if there is no place for a [disc]. */
    fun DrawScope.draw(t: Float, s: Float, full: Boolean, open: Boolean, disc: Boolean = true) {
        drawRect(sky)
        stars(specks, look, t, line, full)
        if (disc) translate(left = -s * 0.15f) { if (state.altitude > -1.2) sunDisc(state, look, sunny, t, line, round) else moonDisc(state, look, line, round) }
        clouds(cloudShapes, look, cloudInk, t, state.wind, s)
        if (state.condition.sky == Sky.FOG) fog(look, t, line)
        if (full && state.condition.sky == Sky.THUNDER) lightning(t, line)
        lands.forEachIndexed { i, path ->
            translate(left = -s * (0.12f + 0.1f * i)) {
                drawPath(path, lerp(look.horizon, hill, 0.4f + 0.3f * i))
                if (i == 1) pines(w, h, land * 0.71f, lerp(hill, Color(0xFF07130F), 0.18f + 0.3f * look.night))
            }
        }
        if (state.condition.wet) falling(state.condition, specks, t, state.wind, h, look, full)
        if (open) drawPath(edge, Color.Black, blendMode = BlendMode.Clear)
    }

    companion object {
        /** The hills have the theme's color; snow lies on them, and the night takes their color away. */
        fun hill(state: SkyState, look: SkyLook, scheme: ColorScheme, dark: Boolean): Color {
            val c = if (dark) lerp(scheme.primaryContainer, scheme.primary, 0.12f) else lerp(scheme.primary, scheme.primaryContainer, 0.42f)
            return lerp(lerp(c, Color.White, if (state.condition.sky == Sky.SNOW) 0.55f else 0f), Color(0xFF0B1020), look.night * (if (dark) 0.35f else 0.45f))
        }
    }
}

/**
 * The sky with its weather, and hills in the theme's color that lead over to the page. It is still while it is
 * not [active]. The last of the hills ends in a soft curve if the picture is [open] to the page below it.
 * [slide] moves the near things more than the far ones, by a part of the width. On a [round] screen the words are
 * in the middle, and the sun and the moon keep to the sides.
 */
@Composable
fun SkyScene(state: SkyState, modifier: Modifier = Modifier, active: Boolean = true, open: Boolean = true, round: Boolean = false, slide: () -> Float = { 0f }) {
    val motion = LocalPrefs.current.sky
    val seconds = rememberSeconds(active && motion != SkyMotion.STILL && decorativeMotion())
    val full = motion == SkyMotion.FULL
    val look = skyLook(state)
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    val hill = remember(state, look, scheme.primary, scheme.primaryContainer, dark) { Scene.hill(state, look, scheme, dark) }
    Spacer(
        modifier.clipToBounds().graphicsLayer { compositingStrategy = if (open) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithCache {
            val scene = Scene(state, look, hill, size, this, round)
            onDrawBehind { with(scene) { draw(seconds.floatValue * if (full) 1f else 0.45f, slide() * size.width, full, open) } }
        },
    )
}

/**
 * The same as a still picture, for widgets, and for the tile on a [watch] with its words in the middle.
 * [round] cuts its corners off; without its [disc] there are words all over it.
 */
fun skyPicture(state: SkyState, scheme: ColorScheme, dark: Boolean, size: DpSize, density: Density, round: Dp = 0.dp, disc: Boolean = true, watch: Boolean = false): ImageBitmap = with(density) {
    val pixels = Size(size.width.toPx(), size.height.toPx())
    val out = ImageBitmap(pixels.width.toInt().coerceAtLeast(1), pixels.height.toInt().coerceAtLeast(1))
    val look = lookOf(state, scheme, dark)
    val scene = Scene(state, look, Scene.hill(state, look, scheme, dark), pixels, this, watch)
    CanvasDrawScope().draw(this, LayoutDirection.Ltr, Canvas(out), pixels) {
        clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, pixels), CornerRadius(round.toPx()))) }) { with(scene) { draw(MOMENT, 0f, full = false, open = false, disc) } }
    }
    out
}

/** A moment, in seconds, at which nothing stands in a corner. */
private const val MOMENT = 3f

/** How high the hills reach at most. */
val LAND = 88.dp

/** How far a range of hills, [land] high, rises above or falls below that at [x], a part of the width [w]. */
private fun swell(x: Float, w: Float, land: Float, phase: Float): Float {
    // Hills keep their width; a wide picture has more of them.
    val waves = w / (land * 5.2f)
    return land * 0.2f * (0.6f * sin(x * waves * 5f + phase) + 0.4f * sin(x * waves * 10.7f + phase * 2.1f))
}

private fun hillPath(w: Float, h: Float, land: Float, phase: Float) = Path().apply {
    // Wider than the page, for the near ones slide.
    moveTo(-w * 0.4f, h)
    for (i in 0..72) {
        val x = -0.4f + i / 72f * 1.8f
        lineTo(x * w, h - land - swell(x, w, land, phase))
    }
    lineTo(w * 1.4f, h)
    close()
}

/** The edge of the page: a soft rise from both sides. */
private fun edgePath(w: Float, h: Float, high: Float) = Path().apply {
    moveTo(0f, h)
    lineTo(0f, h - high * 0.25f)
    cubicTo(w * 0.3f, h - high * 1.15f, w * 0.7f, h - high * 0.1f, w, h - high * 0.75f)
    lineTo(w, h)
    close()
}

private val PINES = listOf(0.07f to 0.9f, 0.115f to 1.25f, 0.15f to 0.8f, 0.52f to 0.75f, 0.55f to 1.05f, 0.83f to 1.15f, 0.87f to 0.8f, 0.905f to 1.3f, 0.95f to 0.95f)

/** Trees on the middle range, which is [land] high. */
private fun DrawScope.pines(w: Float, h: Float, land: Float, color: Color) {
    val unit = minOf(13.dp.toPx(), land * 0.22f)
    for ((x, tall) in PINES) {
        val foot = h - land - swell(x, w, land, 2.6f) + unit * 0.35f
        for (k in 0..2) {
            val top = foot - unit * tall * (0.9f + 0.55f * k)
            val half = unit * tall * (0.42f - 0.1f * k)
            drawPath(Path().apply { moveTo(x * w, top); lineTo(x * w + half, top + unit * tall * 0.85f); lineTo(x * w - half, top + unit * tall * 0.85f); close() }, color)
        }
    }
}

private fun DrawScope.stars(specks: List<Speck>, look: SkyLook, t: Float, line: Float, full: Boolean) {
    if (look.stars <= 0.02f) return
    for (p in specks) {
        val twinkle = 0.62f + 0.38f * sin(t * (0.7f + p.z * 1.4f) + 40 * p.z)
        val depth = 1 - p.y * 0.5f
        drawCircle(Color(0xFFE6EBFF).copy(alpha = look.stars * (0.25f + 0.7f * p.z) * twinkle * depth), (0.5f + 0.9f * p.z).dp.toPx(), Offset(p.x * size.width, p.y * line * 0.95f))
    }
    // Now and then one falls.
    val turn = t % 23f
    if (full && turn < 0.7f && look.stars > 0.6f) {
        val k = (t / 23f).toInt()
        val from = Offset(size.width * (0.35f + 0.13f * (k * 5 % 4)), line * (0.1f + 0.07f * (k * 3 % 4)))
        val p = turn / 0.7f
        val head = from + Offset(size.width * 0.34f * p, line * 0.2f * p)
        val tail = from + Offset(size.width * 0.34f * (p - 0.35f).coerceAtLeast(0f), line * 0.2f * (p - 0.35f).coerceAtLeast(0f))
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = sin(p * PI.toFloat()))), tail, head), tail, head, 2.dp.toPx(), StrokeCap.Round)
    }
}

/** In a low or narrow picture, such as a widget's, the sun and the moon are smaller, and keep away from the text and the upper edge. */
private val DrawScope.small get() = minOf(size.height / 200.dp.toPx(), size.width / 260.dp.toPx()).coerceIn(0.5f, 1f)

/** Where the sun or the moon stands: right of the text, and the higher the closer it is to the middle of its way. */
private fun DrawScope.station(course: Float, high: Float, line: Float) = small.let { s -> Offset(size.width * (0.7f + 0.1f * (1 - s) + (0.14f + 0.08f * s) * course), line * (0.93f - 0.66f * s * high.coerceIn(0f, 1f))) }

/** Half the width of the sun's rays and of the moon on a round screen, as parts of the screen's. */
private const val ROUND_SUN = 0.1f
internal const val ROUND_MOON = 0.085f

/** Where they stand on a round screen, in parts of its width: up on the left of the number, and down on the right of it. */
internal fun discOnRound(course: Float, high: Float) = Offset(if (course < 0.5f) 0.15f else 0.85f, 0.64f - 0.33f * high.coerceIn(0f, 1f))

private fun DrawScope.sunDisc(s: SkyState, look: SkyLook, sun: Morph, t: Float, line: Float, round: Boolean) {
    val seen = (1 - (look.cover - 0.45f) / 0.5f).coerceIn(0f, 1f)
    val high = sin(Math.toRadians(s.altitude.coerceIn(-1.0, 65.0) * 90 / 65)).toFloat() + 0.02f
    val c = if (round) discOnRound(s.course, high) * size.width else station(s.course, high, line)
    val warm = lerp(Color(0xFFFFD257), Color(0xFFFF8A4C), look.dusk * 0.75f)
    // Through a closed cover only a pale spot is left.
    val glow = size.minDimension * (0.42f + 0.1f * look.dusk)
    drawCircle(Brush.radialGradient(listOf(lerp(lerp(Color(0xFFFFEDB8), Color(0xFFFFB07A), look.dusk), look.horizon, 0.8f * (1 - seen)).copy(alpha = 0.3f + 0.36f * seen), Color.Transparent), c, glow), glow, c)
    if (seen <= 0f) return
    val r = if (round) ROUND_SUN * size.width else 34.dp.toPx() * small
    val beat = (sin(t * 1.1f) + 1) / 2
    translate(c.x - r, c.y - r) { drawPath(morphPath(sun, beat, Size(2 * r, 2 * r), t * 9f), warm, alpha = seen) }
    drawCircle(lerp(Color(0xFFFFF3C9), Color(0xFFFFD0A8), look.dusk), r * 0.58f, c, alpha = seen)
}

private fun DrawScope.moonDisc(s: SkyState, look: SkyLook, line: Float, round: Boolean) {
    val seen = (1 - (look.cover - 0.45f) / 0.5f).coerceIn(0f, 1f) * look.night
    // The moon stays in the upper half, out of the way of the words.
    val high = 0.55f + 0.45f * sin(s.course * PI.toFloat())
    val c = if (round) discOnRound(s.course, high) * size.width else station(s.course, high, line)
    val glow = size.minDimension * 0.36f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFC9D4FF).copy(alpha = 0.06f + 0.22f * seen), Color.Transparent), c, glow), glow, c)
    if (seen > 0f) moon(s.moon, s.south, c, if (round) ROUND_MOON * size.width else 25.dp.toPx() * small, seen, look.top)
}

/** Dark plains on the moon: how far right of the middle and above it, and how wide, as parts of the radius. */
private val seas = listOf(Triple(-0.38f, 0.34f, 0.34f), Triple(0.05f, 0.42f, 0.22f), Triple(0.32f, 0.22f, 0.24f), Triple(0.62f, 0.30f, 0.13f), Triple(-0.62f, -0.02f, 0.26f), Triple(-0.2f, -0.28f, 0.17f), Triple(0.42f, -0.12f, 0.15f))

/** The moon as it stands in the sky: in the north lit on the right while it grows, in the [south] on the left. */
fun DrawScope.moon(phase: Float, south: Boolean, c: Offset, r: Float, alpha: Float, night: Color) {
    val bright = Color(0xFFF6F1DC)
    rotate(if (south) 180f else 0f, c) {
        drawCircle(lerp(night, Color(0xFF5A648C), 0.4f), r, c, alpha = alpha)
        val waxing = phase < 0.5f
        val k = cos(2 * PI.toFloat() * phase)
        val rx = r * abs(k)
        val lit = Path().apply {
            // Outer limb on the lit side from the top to the bottom, then the terminator back up.
            arcTo(Rect(c, r), -90f, if (waxing) 180f else -180f, true)
            arcTo(Rect(c.x - rx, c.y - r, c.x + rx, c.y + r), 90f, if (waxing == (k > 0)) -180f else 180f, false)
            close()
        }
        drawPath(lit, bright, alpha = alpha)
        clipPath(lit) { for ((x, y, size) in seas) drawCircle(Color(0xFF6E6A5E), size * r, Offset(c.x + x * r, c.y - y * r), alpha = 0.2f * alpha) }
    }
}

/** A cloud a unit wide, standing on its flat side. */
private fun cloudShape(kind: Int): Path {
    fun disc(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x, y), r)) }
    var all = Path().apply { addRoundRect(RoundRect(Rect(0f, 0.34f, 1f, 0.5f), CornerRadius(0.08f))) }
    val discs = when (kind) {
        0 -> listOf(disc(0.24f, 0.34f, 0.13f), disc(0.46f, 0.25f, 0.19f), disc(0.7f, 0.33f, 0.14f))
        1 -> listOf(disc(0.2f, 0.36f, 0.1f), disc(0.38f, 0.28f, 0.14f), disc(0.6f, 0.22f, 0.18f), disc(0.8f, 0.35f, 0.12f))
        else -> listOf(disc(0.3f, 0.32f, 0.15f), disc(0.58f, 0.3f, 0.17f), disc(0.78f, 0.38f, 0.09f))
    }
    for (d in discs) all = Path().apply { op(all, d, PathOperation.Union) }
    return all
}

/** Where a cloud floats, how large it is and how fast it drifts. */
private val FLOATS = listOf(
    floatArrayOf(0.50f, 0.54f, 0.52f, 1f, 0f), floatArrayOf(0.86f, 0.30f, 0.44f, 0.7f, 1f), floatArrayOf(0.15f, 0.40f, 0.40f, 0.85f, 2f), floatArrayOf(0.72f, 0.12f, 0.56f, 0.55f, 1f),
    floatArrayOf(0.30f, 0.62f, 0.62f, 1.15f, 2f), floatArrayOf(0.98f, 0.56f, 0.60f, 1.05f, 0f), floatArrayOf(0.55f, 0.02f, 0.70f, 0.45f, 2f), floatArrayOf(0.05f, 0.08f, 0.64f, 0.5f, 1f),
)

private fun DrawScope.clouds(shapes: List<Path>, look: SkyLook, ink: Brush, t: Float, wind: Float, slide: Float) {
    val count = when { look.cover < 0.1f -> 0; look.cover < 0.3f -> 1; look.cover < 0.5f -> 3; look.cover < 0.75f -> 4; else -> FLOATS.size }
    val unit = maxOf(size.height * 0.95f, minOf(size.width, size.height * 1.6f) * 0.9f)
    for (i in 0 until count) {
        val (x, y, scale, near, kind) = FLOATS[i]
        val wide = scale * unit * 0.62f
        val span = size.width + wide
        val left = ((x * span + t * (2.2f + wind.coerceAtMost(20f) * 0.7f) * near * density - slide * 0.3f * near).mod(span)) - wide
        translate(left, y * size.height * 0.8f) {
            // The brush stays with the sky, so a cloud brightens as it leaves the text behind.
            val shape = Path().apply { addPath(shapes[kind.toInt()]); transform(androidx.compose.ui.graphics.Matrix().apply { scale(wide, wide) }) }
            translate(-left, 0f) { shape.translate(Offset(left, 0f)); drawPath(shape, ink, alpha = if (look.cover > 0.8f) 0.55f + 0.2f * near else 0.9f) }
        }
    }
}

private fun DrawScope.fog(look: SkyLook, t: Float, line: Float) {
    for (i in 0..5) {
        val y = line * (0.3f + 0.125f * i)
        val sway = size.width * 0.08f * sin(t * (0.14f + 0.03f * i) + i * 1.9f)
        val high = line * 0.05f
        drawRoundRect(
            Brush.horizontalGradient(listOf(Color.Transparent, look.cloud.copy(alpha = 0.10f + 0.05f * i), Color.Transparent), -size.width * 0.1f + sway, size.width * 1.1f + sway),
            Offset(-size.width * 0.1f + sway, y), Size(size.width * 1.2f, high), CornerRadius(high / 2),
        )
    }
}

private val BOLTS = listOf(floatArrayOf(0f, 0f, -0.05f, 0.3f, 0.02f, 0.34f, -0.06f, 0.62f, 0f, 0.65f, -0.07f, 1f), floatArrayOf(0f, 0f, 0.04f, 0.26f, -0.02f, 0.32f, 0.05f, 0.6f, 0.01f, 0.66f, 0.07f, 1f))

/** Two short flashes every few seconds, far fewer than could hurt anyone. */
private fun DrawScope.lightning(t: Float, line: Float) {
    val round = (t / 7.3f).toInt()
    val at = t % 7.3f
    val power = when { at < 0.09f -> 1f; at in 0.17f..0.42f -> 1 - (at - 0.17f) / 0.25f; else -> return }
    drawRect(Color(0xFFE9E4FF), alpha = 0.16f * power)
    val bolt = BOLTS[round % 2]
    val x = size.width * (0.62f + 0.1f * (round * 3 % 4))
    val path = Path().apply { for (i in bolt.indices step 2) Offset(x + bolt[i] * size.width, line * (0.28f + 0.68f * bolt[i + 1])).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    drawPath(path, Color(0xFFFFF4C9), alpha = 0.35f * power, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, Color.White, alpha = power, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.falling(c: Condition, specks: List<Speck>, t: Float, wind: Float, h: Float, look: SkyLook, full: Boolean) {
    val slant = (wind / 14f).coerceIn(0f, 0.9f)
    val many = (when (c.strength) { 1 -> 34; 2 -> 70; else -> 125 } * (if (c.sky == Sky.DRIZZLE) 0.8f else 1f) * (if (full) 1f else 0.6f)).toInt().coerceAtMost(specks.size)
    val snow = c.sky == Sky.SNOW
    val ink = if (snow) Color.White else lerp(Color(0xFFD5E7FF), Color(0xFF9FB6DA), look.night * 0.5f)
    for (i in 0 until many) {
        val p = specks[i]
        val flake = snow || c.sky == Sky.FREEZING_RAIN && i % 3 == 0 || c.hail && i % 6 == 0
        // The near ones are larger and faster. All of them fade out over the hills.
        val speed = if (snow) 0.05f + 0.07f * p.z else if (c.sky == Sky.DRIZZLE) 0.4f + 0.3f * p.z else 0.8f + 0.6f * p.z
        val y = (p.y + t * speed) % 1f
        val drift = if (snow) 0.02f * sin(t * (0.5f + p.z) + 30 * p.x) - y * slant * 0.5f else -y * slant * 0.45f
        val x = (p.x * 1.4f + drift).mod(1.4f) - 0.2f
        val at = Offset(x * size.width, y * h)
        val fade = ((1 - y) / 0.22f).coerceIn(0f, 1f)
        if (flake) {
            drawCircle(ink, (if (snow) 1.2f + 2.3f * p.z else 1.7f).dp.toPx(), at, alpha = (0.45f + 0.5f * p.z) * fade)
        } else {
            val long = (if (c.sky == Sky.DRIZZLE) 6f else 11f + 11f * p.z).dp.toPx()
            drawLine(ink, at, Offset(at.x - long * slant * 0.6f, at.y + long), (1f + p.z * 0.8f).dp.toPx(), StrokeCap.Round, alpha = (0.2f + 0.4f * p.z) * fade)
        }
    }
}
