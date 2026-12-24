@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Polar
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.ui.expressive.morphPath
import com.l0gic0l.materialradar.ui.expressive.stackShape
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberSeconds
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val SPACE = Color(0xFF0B1022)
private val STAR = Color(0xFFDDE4FF)

/** The sun's altitude every ten minutes of the day. */
private const val STEPS = 144

/** What the light of a day is like, in words. */
internal object SunWords {
    fun title(date: LocalDate, at: LatLon, zone: ZoneId, now: ZonedDateTime, units: Units): String {
        val sun = SunMoon.sunDay(date, at.lat, at.lon, zone)
        if (sun.polar == Polar.ALWAYS_UP) return "The sun does not set today"
        if (sun.polar == Polar.ALWAYS_DOWN) return "The sun does not rise today"
        val rise = sun.sunrise
        val set = sun.sunset
        return when {
            rise != null && now < rise -> "Sunrise in ${span(Duration.between(now, rise))}"
            set != null && now < set -> "Sunset in ${span(Duration.between(now, set))}"
            else -> SunMoon.sunDay(date.plusDays(1), at.lat, at.lon, zone).sunrise?.let { "Sunrise at ${units.time(it)}" } ?: "The sun is down"
        }
    }

    /** "9 h 17 min of daylight, 12 s longer than yesterday". */
    fun daylight(date: LocalDate, at: LatLon, zone: ZoneId): String {
        val today = SunMoon.sunDay(date, at.lat, at.lon, zone).dayLength
        val more = today.seconds - SunMoon.sunDay(date.minusDays(1), at.lat, at.lon, zone).dayLength.seconds
        val change = when { abs(more) < 5 -> "the same as yesterday"; else -> (if (abs(more) < 60) "${abs(more)} s" else "${(abs(more) / 60.0).roundToInt()} min") + (if (more > 0) " longer" else " shorter") + " than yesterday" }
        return "${span(today)} of daylight, $change"
    }

    fun span(d: Duration): String = ((d.seconds + 30) / 60).let { m -> if (m < 60) "$m min" else "${m / 60} h ${m % 60} min" }
}

/** The day as a sky from midnight to midnight with the sun on its way, and the moon of tonight below. */
@Composable
internal fun SunCard(at: LatLon, zone: ZoneId, now: Instant, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val here = now.atZone(zone)
    val date = here.toLocalDate()
    val sun = remember(date, at, zone) { SunMoon.sunDay(date, at.lat, at.lon, zone) }
    val path = remember(date, at, zone) { SunMoon.sunPath(date, at.lat, at.lon, zone, STEPS) }
    val moon = remember(date, at, zone) { SunMoon.moonDay(date, at.lat, at.lon, zone) }
    val start = remember(date, zone) { date.atStartOfDay(zone) }
    val whole = remember(date, zone) { Duration.between(start, date.plusDays(1).atStartOfDay(zone)).toMillis().toFloat() }
    fun part(t: ZonedDateTime) = Duration.between(start, t).toMillis() / whole
    val labels = listOfNotNull(sun.sunrise, sun.sunset).filter { it.toLocalDate() == date }.map { part(it) to units.time(it) }
    val hours = listOf(6, 12, 18).map { part(date.atTime(it, 0).atZone(zone)) to units.hour(date.atTime(it, 0).atZone(zone)) }
    val type = MaterialTheme.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Surface(shape = stackShape(0, 2), color = SPACE, contentColor = STAR, modifier = Modifier.fillMaxWidth()) {
            Column {
                SunPicture(path, swinging(part(here), (part(here) - 0.3f).coerceAtLeast(0f)), labels, hours, Modifier.fillMaxWidth().height(176.dp).semantics { contentDescription = "The way of the sun over the day" })
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp).semantics(mergeDescendants = true) { heading() }) {
                    Text(SunWords.title(date, at, zone, here, units), style = type.titleLarge, fontWeight = FontWeight.Bold)
                    Text(remember(date, at, zone) { SunWords.daylight(date, at, zone) }, style = type.bodyMedium, color = STAR.copy(alpha = 0.85f))
                    sun.goldenEvening?.takeIf { here < it.end }?.let { Text("Golden hour from ${units.time(it.start)} to ${units.time(it.end)}", style = type.bodyMedium, color = STAR.copy(alpha = 0.85f)) }
                }
            }
        }
        Surface(shape = stackShape(1, 2), color = SPACE, contentColor = STAR, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(64.dp)) {
                    val lit = moon.illuminated.toFloat()
                    drawCircle(Brush.radialGradient(0.72f to Color(0xFFF6F1DC).copy(alpha = 0.3f * lit), 1f to Color.Transparent), size.minDimension / 2)
                    moon(moon.phase.toFloat(), at.lat < 0, center, size.minDimension * 0.4f, 1f, SPACE)
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(moon.phaseName, style = type.titleMedium, fontWeight = FontWeight.Bold)
                    val ways = listOfNotNull(moon.rise?.let { "rises ${units.time(it)}" }, moon.set?.let { "sets ${units.time(it)}" })
                    Text(listOf("${(moon.illuminated * 100).roundToInt()}% lit").plus(ways).joinToString(", "), style = type.bodyMedium, color = STAR.copy(alpha = 0.85f))
                    Text("Full moon on ${DAY.format(moon.nextFull)}", style = type.bodyMedium, color = STAR.copy(alpha = 0.85f))
                }
            }
        }
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

/** A small picture to be stretched smoothly over a large space. */
private inline fun picture(width: Int, height: Int, color: (Int, Int) -> Color): ImageBitmap {
    val pixels = IntArray(width * height)
    for (y in 0 until height) for (x in 0 until width) pixels[y * width + x] = color(x, y).toArgb()
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** An altitude as it is drawn: true above the horizon, and closer and closer together the deeper the sun is below it. */
private fun drawn(altitude: Float) = if (altitude >= 0) altitude else altitude / (1 - altitude / 25f)

@Composable
private fun SunPicture(h: FloatArray, spot: Float, labels: List<Pair<Float, String>>, hours: List<Pair<Float, String>>, modifier: Modifier) {
    val moving = decorativeMotion()
    val seconds = rememberSeconds(moving)
    val measurer = rememberTextMeasurer()
    val rays = remember { Morph(MaterialShapes.Sunny, MaterialShapes.VerySunny) }
    val stars = remember { Random(11).let { r -> List(80) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } } }
    val small = MaterialTheme.typography.labelMedium
    Spacer(
        modifier.drawWithCache {
            val sky = picture(h.size, 20) { x, y -> SkyLook.clearSky(h[x]).let { (top, low) -> lerp(top, low, (y / 19f).pow(1.7f)) } }
            val top = maxOf(h.max(), 12f) * 1.34f
            val bottom = minOf(drawn(h.min()), -4f) - 4f
            // The ground is never too low for the hours that are written on it.
            val horizon = minOf(size.height * top / (top - bottom), size.height - 28.dp.toPx())
            fun y(altitude: Float) = drawn(altitude).let { if (it >= 0) horizon * (1 - it / top) else horizon + (size.height - horizon) * it / bottom }
            fun height(t: Float) = (t.coerceIn(0f, 1f) * STEPS).let { at -> at.toInt().coerceAtMost(STEPS - 1).let { i -> h[i] + (h[i + 1] - h[i]) * (at - i) } }
            val path = Path().apply { h.forEachIndexed { i, a -> (size.width * i / STEPS).let { x -> if (i == 0) moveTo(x, y(a)) else lineTo(x, y(a)) } } }
            onDrawBehind {
                drawImage(sky, dstSize = IntSize(size.width.roundToInt(), horizon.roundToInt()), filterQuality = FilterQuality.Medium)
                for ((x, y, z) in stars) {
                    val dark = ((-height(x) - 9f) / 7f).coerceIn(0f, 1f)
                    if (dark > 0f) drawCircle(STAR.copy(alpha = dark * (0.35f + 0.6f * z) * if (moving) 0.6f + 0.4f * sin(seconds.floatValue * (0.6f + z) + 40 * z) else 0.8f), (0.5f + z).dp.toPx(), Offset(x * size.width, y * horizon * 0.94f))
                }
                for ((t, name) in hours) {
                    val text = measurer.measure(name, small.copy(color = STAR.copy(alpha = 0.75f)))
                    drawLine(STAR.copy(alpha = 0.25f), Offset(t * size.width, horizon), Offset(t * size.width, horizon + 5.dp.toPx()), 1.dp.toPx())
                    drawText(text, topLeft = Offset(t * size.width - text.size.width / 2, size.height - text.size.height - 2.dp.toPx()))
                }
                clipRect(bottom = horizon) { drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) }
                clipRect(top = horizon) { drawPath(path, STAR.copy(alpha = 0.3f), style = Stroke(2.dp.toPx())) }
                drawLine(STAR.copy(alpha = 0.45f), Offset(0f, horizon), Offset(size.width, horizon), 1.dp.toPx())
                val sunAt = spot.coerceIn(0f, 1f)
                for ((t, name) in labels) {
                    val x = t * size.width
                    drawCircle(SPACE, 6.dp.toPx(), Offset(x, horizon))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(x, horizon))
                    // Written on the night's side of it, where the path does not run, and out of the sun's way.
                    val text = measurer.measure(name, small.copy(color = Color.White, fontWeight = FontWeight.Bold))
                    val gap = maxOf(9.dp.toPx(), 24.dp.toPx() - abs(sunAt * size.width - x))
                    val left = if (height(t + 0.01f) > height(t - 0.01f)) x - gap - text.size.width else x + gap
                    drawText(text, topLeft = Offset(left.coerceIn(4.dp.toPx(), size.width - text.size.width - 4.dp.toPx()), horizon - text.size.height - 5.dp.toPx()))
                }
                // The sun: rays that turn and swell by day, a pale disc below the horizon.
                val altitude = height(sunAt)
                val c = Offset(sunAt * size.width, y(altitude))
                val up = ((altitude + 1.5f) / 3f).coerceIn(0f, 1f)
                drawLine(Color.White.copy(alpha = 0.35f), Offset(c.x, minOf(c.y, horizon)), Offset(c.x, horizon), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val glow = 58.dp.toPx()
                if (up > 0f) drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = 0.75f * up), Color.Transparent), c, glow), glow, c)
                val r = 15.dp.toPx() * (0.7f + 0.3f * up)
                val beat = (sin(seconds.floatValue * 1.4f) + 1) / 2
                translate(c.x - r, c.y - r) { drawPath(morphPath(rays, beat, Size(2 * r, 2 * r), seconds.floatValue * 14f), lerp(Color(0xFF8E93B0), Color(0xFFFFD257), up)) }
                drawCircle(lerp(Color(0xFFB9BEDB), Color(0xFFFFF3C9), up), r * 0.55f, c)
            }
        },
    )
}
