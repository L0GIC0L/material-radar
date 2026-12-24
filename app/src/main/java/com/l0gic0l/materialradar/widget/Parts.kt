package com.l0gic0l.materialradar.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.l0gic0l.materialradar.R
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.schemeOf
import com.l0gic0l.materialradar.ui.weather.GlyphColors
import com.l0gic0l.materialradar.ui.weather.Heat
import com.l0gic0l.materialradar.ui.weather.weatherPicture
import kotlin.math.roundToInt

/** The colors of the app for a widget. The home screen changes between the two by itself as day and night do. */
internal class Inks(val light: ColorScheme, val dark: ColorScheme) {
    fun of(pick: ColorScheme.() -> Color): ColorProvider = ColorProvider(day = light.pick(), night = dark.pick())
}

@Composable
internal fun inks(prefs: UiPrefs): Inks = LocalContext.current.let { c -> remember(prefs) { Inks(schemeOf(c, prefs, false), schemeOf(c, prefs, true)) } }

/** From Android 12 on, the home screen says how round a widget is; before, nobody does. */
private val rounded get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The outline of the whole widget, in [color]. */
@Composable
internal fun GlanceModifier.ground(color: ColorProvider): GlanceModifier =
    if (rounded) appWidgetBackground().background(color).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    else appWidgetBackground().background(ImageProvider(R.drawable.widget_ground), colorFilter = ColorFilter.tint(color))

/** How round a picture that fills the widget has to be, and one that lies in it with a margin of 8 dp. */
internal fun outerCorner(context: Context): Dp = corner(context, 24.dp) { android.R.dimen.system_app_widget_background_radius }
internal fun innerCorner(context: Context): Dp = corner(context, 16.dp) { android.R.dimen.system_app_widget_inner_radius }
private fun corner(context: Context, before: Dp, id: () -> Int): Dp = if (rounded) (context.resources.getDimension(id()) / context.resources.displayMetrics.density).dp else before

internal fun words(color: ColorProvider, size: Float, bold: Boolean = false, align: TextAlign = TextAlign.Start) = TextStyle(color, size.sp, if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align)

/** How large the person has set letters, for what fits. */
internal val Context.letters get() = resources.configuration.fontScale.coerceIn(0.85f, 2f)

/** How high a line with letters of [sp] is, in dp. Android leaves room above and below them, rounds both up, and lets small letters grow more than large ones. */
internal fun Context.line(sp: Float): Float = resources.displayMetrics.let { (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, it) * 1.33f + 1.5f) / it.density }

/** How wide [text] is in bold letters of [sp], in dp. */
internal fun Context.width(text: String, sp: Float): Float = resources.displayMetrics.let { d ->
    Paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, d) }.measureText(text) / d.density
}

/** The lines that [text] in letters of [sp] breaks into, where each has [room] dp. */
internal fun Context.broken(text: String, sp: Float, room: Float): List<String> = text.split(' ').fold(emptyList()) { rows, word ->
    val longer = rows.lastOrNull()?.let { "$it $word" }
    if (longer != null && width(longer, sp) <= room) rows.dropLast(1) + longer else rows + word
}

/** The size of letters, 14 or a little less, in which all of [text] fits on [lines] lines of [room] dp. */
internal fun Context.fitting(text: String, room: Float, lines: Int = 1): Float? =
    listOf(14f, 13f, 12f, 11f).firstOrNull { sp -> broken(text, sp, room).let { it.size <= lines && it.all { row -> width(row, sp) <= room } } }

/** The symbol of the weather. Its colors suit both light and dark, for a picture cannot change by itself. */
@Composable
internal fun Glyph(code: Int, day: Boolean, size: Dp, prefs: UiPrefs, inks: Inks, on: ColorProvider? = null) {
    val density = LocalContext.current.resources.displayMetrics.density
    val picture = remember(code, day, size, prefs.icons, density) {
        val colors = if (prefs.icons == IconStyle.COLORFUL) GlyphColors.of(IconStyle.COLORFUL, inks.light, dark = false) else Color.White.let { GlyphColors(it, it, it, it, it, it, it, it, line = true) }
        weatherPicture(code, day, colors, (size.value * density).roundToInt()).asAndroidBitmap()
    }
    val tint = when (prefs.icons) { IconStyle.COLORFUL -> null; IconStyle.THEME -> on ?: inks.of { primary }; IconStyle.LINE -> on ?: inks.of { onSurface } }
    Image(ImageProvider(picture), Condition.of(code).label(day), GlanceModifier.size(size), colorFilter = tint?.let(ColorFilter::tint))
}

/** The span between the [low] and the [high] of a day on the scale from the [coldest] to the [warmest], or null for a single color. */
internal fun rangePicture(low: Double, high: Double, coldest: Double, warmest: Double, wide: Dp, density: Float, colorful: Boolean): ImageBitmap {
    val size = Size((wide.value * density).coerceAtLeast(1f), 6 * density)
    val out = ImageBitmap(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(out), size) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(if (colorful) Color(0x33808080) else Color.White.copy(alpha = 0.22f), cornerRadius = round)
        fun x(t: Double) = ((t - coldest) / (warmest - coldest)).toFloat() * (size.width - size.height)
        val from = x(low)
        val wideOf = x(high) - from + size.height
        val brush = if (colorful) Brush.horizontalGradient((0..4).map { Heat.of(low + (high - low) * it / 4, dark = false) }, from, from + wideOf) else Brush.horizontalGradient(listOf(Color.White, Color.White))
        drawRoundRect(brush, Offset(from, 0f), Size(wideOf, size.height), round)
    }
    return out
}
