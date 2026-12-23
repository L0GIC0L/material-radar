package com.l0gic0l.materialradar.wear.glance

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.material3.ColorScheme as PhoneColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp as composeDp
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.ImageDimension
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_END
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_START
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_TOP
import androidx.wear.protolayout.ResourceBuilders.ImageResource
import androidx.wear.protolayout.layout.basicImage
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.layout.inlineImageResource
import androidx.wear.protolayout.layout.row
import androidx.wear.protolayout.layout.spacer
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.materialScopeWithResources
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.background
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.clip
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.modifiers.padding
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import androidx.wear.tiles.tile
import androidx.wear.tiles.timeInterval
import androidx.wear.tiles.timeline
import androidx.wear.tiles.timelineEntry
import com.google.common.util.concurrent.ListenableFuture
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.ui.weather.DayWords
import com.l0gic0l.materialradar.ui.weather.GlyphColors
import com.l0gic0l.materialradar.ui.weather.SkyState
import com.l0gic0l.materialradar.ui.weather.of
import com.l0gic0l.materialradar.ui.weather.skyPicture
import com.l0gic0l.materialradar.ui.weather.weatherPicture
import com.l0gic0l.materialradar.wear.MainActivity
import com.l0gic0l.materialradar.wear.WatchApp
import com.l0gic0l.materialradar.wear.ui.OLD
import com.l0gic0l.materialradar.wear.ui.colorsOf
import com.l0gic0l.materialradar.widget.Scene
import com.l0gic0l.materialradar.widget.Strip
import com.l0gic0l.materialradar.widget.sceneOf
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers

/** What a tile shows for a while, and how it is read out. */
internal class Slide(val span: Span?, val aloud: String, val draw: MaterialScope.() -> LayoutElement)

/** What the tiles are painted with. A picture that shows up again, such as the symbol of the same weather, is sent only once. */
internal class Paints(val known: Known, val colors: PhoneColors, val density: Float) {
    val glyphs = GlyphColors.of(known.prefs.icons, colors, dark = true)
    private val made = mutableMapOf<String, ImageResource>()

    fun picture(id: String, format: Bitmap.CompressFormat, draw: () -> Bitmap): ImageResource = made.getOrPut(id) {
        val bitmap = draw()
        val bytes = ByteArrayOutputStream().also { bitmap.compress(format, 85, it) }.toByteArray()
        imageResource(inlineImage = inlineImageResource(bytes, bitmap.width, bitmap.height))
    }
}

/**
 * A tile about the first place. The answer always comes at once, from what is known, and for the next hours or
 * days as well, so that it stays right while the watch sleeps. What has become old is fetched after that.
 */
abstract class PlaceTile internal constructor(private val waitingFor: String, private val radar: Boolean = false) : TileService() {
    final override fun onTileRequest(request: TileRequest): ListenableFuture<Tile> = SuspendToFutureAdapter.launchFuture(Dispatchers.Default, launchUndispatched = false) { answer(request) }

    internal suspend fun answer(request: TileRequest): Tile {
        val app = WatchApp.of(this)
        val known = app.known()
        val place = known.place
        val paints = Paints(known, colorsOf(this, known.prefs), resources.displayMetrics.density)
        val action = open(place)
        val slides = if (place == null) listOf(Slide(null, "") { invitation(action) }) else slides(app, place, paints).ifEmpty { listOf(Slide(null, "${place.name}: $waitingFor") { waiting(place, waitingFor) }) }
        val entries = slides.mapIndexed { i, slide ->
            val layout = materialScopeWithResources(this, request.scope, request.deviceConfiguration, allowDynamicTheme = false, defaultColorScheme = paints.colors.forTiles()) {
                val modifier = LayoutModifier.clickable(action).let { if (slide.aloud.isEmpty()) it else it.contentDescription(slide.aloud) }
                box(slide.draw(this), width = expand(), height = expand(), modifier = modifier)
            }
            // The last one stays until there is something new.
            timelineEntry(layout, slide.span?.let { timeInterval(it.start.epochSecond.seconds, if (i == slides.lastIndex) Duration.INFINITE else it.end.epochSecond.seconds) })
        }
        // Older systems fetch the pictures in a second call, and the library finds them again only if this is not empty.
        return tile(timeline(*entries.toTypedArray()), freshness(known), resourcesVersion = "1")
    }

    /** What there is to see, one after the other, or nothing as long as nothing is known. It is up to this to have fetched what is old. */
    internal abstract suspend fun slides(app: WatchApp, place: Place, paints: Paints): List<Slide>

    /** How long until the system is to ask again. */
    internal open fun freshness(known: Known): Duration = known.prefs.refreshMinutes.let { if (it > 0) it.minutes else 6.hours }

    private fun open(place: Place?) = ActionBuilders.launchAction(
        ComponentName(this, MainActivity::class.java),
        MainActivity.intent(this, radar && place != null, place?.id).extras!!.let { extras ->
            @Suppress("DEPRECATION") extras.keySet().associateWith { extras.get(it) }.mapNotNull { (key, value) ->
                when (value) { is Boolean -> key to ActionBuilders.booleanExtra(value); is String -> key to ActionBuilders.stringExtra(value); else -> null }
            }.toMap()
        },
    )
}

/** The weather now and in the next hours, under the sky as it is. */
class WeatherTile : PlaceTile("The weather is on its way") {
    override suspend fun slides(app: WatchApp, place: Place, paints: Paints): List<Slide> {
        val known = paints.known
        if (known.stale) Refresh.ask(this)
        val f = known.report?.forecast ?: return emptyList()
        return f.hoursAhead(known.now, 6).mapIndexed { i, span ->
            val t = if (i == 0) span.start else span.middle
            val alert = known.report.alerts.firstOrNull { it.activeAt(t) }
            val now = f.nowAt(t)
            Slide(span, spoken(place, now, f.daysFrom(t, 1).firstOrNull(), known.units) + alert?.let { ". ${it.event}" }.orEmpty()) {
                val size = DpSize(wide.composeDp, high.composeDp)
                // Hours ahead a rougher sky will do; most of them are never seen.
                val sky = paints.picture("sky $i", Bitmap.CompressFormat.WEBP_LOSSY) { skyPicture(SkyState.of(now, place.at, f.zoneId, t), paints.colors, true, size, Density(if (i == 0) paints.density else 1f), watch = true).asAndroidBitmap() }
                box(image(sky, "sky $i", expand(), expand()), weather(place, f, alert, t, paints), width = expand(), height = expand(), horizontalAlignment = HORIZONTAL_ALIGN_CENTER, verticalAlignment = VERTICAL_ALIGN_CENTER)
            }
        }
    }
}

/** The next days, one below the other. */
class DaysTile : PlaceTile("The weather is on its way") {
    override suspend fun slides(app: WatchApp, place: Place, paints: Paints): List<Slide> {
        val known = paints.known
        if (known.stale) Refresh.ask(this)
        val f = known.report?.forecast ?: return emptyList()
        return f.daysAhead(known.now, 3).map { span ->
            val days = f.daysFrom(span.start, 5)
            fun say(d: Day) = "${DayWords.name(f, d, span.start)} ${Condition.of(d.code).label(true)}, high ${known.units.temp(d.high)}, low ${known.units.temp(d.low)}"
            Slide(span, "${place.name}: ${days.joinToString(". ", transform = ::say)}") { days(place, f, span.start, paints) }
        }
    }
}

/** The newest picture of the radar around the place. */
class RadarTile : PlaceTile("The radar is on its way", radar = true) {
    override suspend fun slides(app: WatchApp, place: Place, paints: Paints): List<Slide> {
        val known = paints.known
        val strip = app.radars.read(RADAR_TILE, app.radarScene(place))
        val shot = strip?.frames?.lastOrNull()
        val now = known.now.epochSecond
        if (shot == null || now - strip.made !in 0 until EVERY) Refresh.ask(this, radar = true)
        if (shot == null) return emptyList()
        val hours = (now - shot.time) / 3600
        val time = if (hours > 0) "$hours h ago" else known.units.time(Instant.ofEpochSecond(shot.time).atZone(known.report?.forecast?.zoneId ?: ZoneId.systemDefault()))
        val map = known.prefs.radar.map
        // Where this takes two lines, no name is broken in two.
        val credit = "${strip.credit}, ${BaseMap.credit(map).replace("© OpenMapTiles ", "").replace(' ', '\u00A0').replace(",\u00A0", ", ")}"
        val inks = if (map == MapStyle.LIGHT) Inks.ON_LIGHT else Inks.ON_DARK
        return listOf(Slide(null, "Radar around ${place.name}, $time") {
            val picture = paints.picture("radar", Bitmap.CompressFormat.WEBP_LOSSY) { radarPicture(strip, (wide * paints.density).roundToInt(), (high * paints.density).roundToInt(), inks, paints) }
            radar(place, time, credit, inks, picture)
        })
    }

    override fun freshness(known: Known) = EVERY.seconds

    private companion object {
        /** Seconds after which there is a newer picture. */
        const val EVERY = 600
    }
}

/** The pictures of the radar tile are kept under this number. */
internal const val RADAR_TILE = 1

/** About 180 kilometers from edge to edge: what will be here within two hours. */
private const val REACH = 6.2

/** What the radar tile shows. */
internal fun WatchApp.radarScene(place: Place): Scene {
    val prefs = weather.state.value.prefs
    val screen = resources.configuration
    return sceneOf(place, REACH, screen.screenWidthDp, screen.screenHeightDp, loop = false, prefs.radar, colorsOf(this, prefs), dark = true)
}

/** Colors that can be read on a map: of the words and of who made it, of what lies behind them, and of the land until there is a map. */
private enum class Inks(val words: Color, val credit: Color, val shade: Int, val land: Int) {
    ON_DARK(Color.White, Color(0xFFD5D9E0), 0xB3000000.toInt(), 0xFF15181C.toInt()),
    ON_LIGHT(Color(0xFF15181C), Color(0xFF3C4148), 0xB3FFFFFF.toInt(), 0xFFF2F4F7.toInt()),
}

/** The map, the rain on it, and the place in the middle; plainer where the words are. */
private fun radarPicture(strip: Strip, width: Int, height: Int, inks: Inks, paints: Paints): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val all = RectF(0f, 0f, width.toFloat(), height.toFloat())
    val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    canvas.drawColor(inks.land)
    strip.map?.let { canvas.drawBitmap(it, null, all, smooth) }
    canvas.drawBitmap(strip.frames.last().picture, null, all, smooth)
    for ((from, to) in listOf(0f to height * 0.42f, height.toFloat() to height * 0.74f)) canvas.drawRect(0f, minOf(from, to), all.right, maxOf(from, to), Paint().apply { shader = LinearGradient(0f, from, 0f, to, inks.shade, inks.shade and 0xFFFFFF, Shader.TileMode.CLAMP) })
    val dot = 5 * paints.density
    canvas.drawCircle(all.centerX(), all.centerY(), dot * 1.45f, Paint(smooth).apply { color = Color.White.toArgb() })
    canvas.drawCircle(all.centerX(), all.centerY(), dot, Paint(smooth).apply { color = paints.colors.primaryContainer.toArgb() })
    return out
}

private val MaterialScope.wide get() = deviceConfiguration.screenWidthDp.toFloat()
private val MaterialScope.high get() = deviceConfiguration.screenHeightDp.toFloat()

/** The size of the letters as it is set on the watch. */
private val MaterialScope.letters get() = deviceConfiguration.fontScale.takeIf { it > 0 } ?: 1f

/** How wide the round screen is at [y]. */
private fun MaterialScope.chord(y: Float): Float = across(high / 2, high / 2 - y)

/** How wide something of that [height] can be that ends at [y], if its round ends are not to touch the edge of the screen. */
private fun MaterialScope.shelf(y: Float, height: Float): Float = height + across((high - height) / 2, y - (high + height) / 2)

/** How wide a circle of the radius [r] is at that distance from its middle. */
private fun across(r: Float, off: Float): Float = 2 * sqrt((r * r - off * off).coerceAtLeast(0f))

private fun MaterialScope.image(picture: ImageResource, id: String, width: ImageDimension, height: ImageDimension) = protoLayoutScope.basicImage(picture, width, height, protoLayoutResourceId = id)

private fun MaterialScope.symbol(code: Int, day: Boolean, size: Float, paints: Paints): LayoutElement {
    val id = "weather $code $day"
    return image(paints.picture(id, Bitmap.CompressFormat.PNG) { weatherPicture(code, day, paints.glyphs, (22 * paints.density).roundToInt()).asAndroidBitmap() }, id, dp(size), dp(size))
}

private fun MaterialScope.line(words: String, typography: Int, color: Color = Color.White, most: Int = 1): LayoutElement = text(words.layoutString, typography = typography, color = color.toArgb().argb, maxLines = most)

/** A line that may take no more than [room], because the screen is round there. */
private fun within(room: Float, line: LayoutElement): LayoutElement = box(line, width = dp(room), horizontalAlignment = HORIZONTAL_ALIGN_CENTER)

private fun MaterialScope.weather(place: Place, f: Forecast, alert: Alert?, t: Instant, paints: Paints): LayoutElement {
    val units = paints.known.units
    val now = f.nowAt(t)
    // Before version 1.200, on Wear OS 3, tiles leave more room above and below the letters.
    val first = deviceConfiguration.rendererSchemaVersion.let { it.major == 1 && it.minor < 200 }
    val leading = if (first) 1.33f else 1.18f
    val (digits, size) = when {
        first && letters > 1.1f -> Typography.NUMERAL_MEDIUM to 40
        first || wide < 210 -> Typography.NUMERAL_LARGE to 50
        else -> Typography.NUMERAL_EXTRA_LARGE to 60
    }
    val text = 14.4f * leading * letters
    val number = size * leading
    val panel = 4 + 25 * leading * letters + 20 + 6
    // Name, number and hours come first; what is left is for the lines between them.
    val room = ((high * 0.92f - text - number - panel - 4) / text).toInt()
    val sky = if (alert == null) line(Condition.of(now.code).label(now.day), Typography.BODY_MEDIUM) else paints.colors.of(alert.severity).let { (ground, ink) ->
        box(line(alert.event, Typography.LABEL_SMALL, ink), modifier = LayoutModifier.background(ground.toArgb().argb).clip(10f).padding(horizontal = 8f, vertical = 0f))
    }
    val more = if (t.epochSecond - f.fetchedAt > OLD) line(Words.age(Instant.ofEpochSecond(f.fetchedAt), t), Typography.LABEL_SMALL) else f.daysFrom(t, 1).firstOrNull()?.let { day ->
        val (highest, lowest) = bounds(now, day)
        row(line("↑${units.temp(highest)}", Typography.LABEL_SMALL), spacer(width = dp(10f)), line("↓${units.temp(lowest)}", Typography.LABEL_SMALL))
    }
    val lines = listOfNotNull(within(wide * 0.94f, sky), more).take(room.coerceAtLeast(1))
    val shelf = shelf((high + text * (1 + lines.size) + number + 4 + panel) / 2, panel) - 2 * SIDE
    val count = (shelf / (35f * letters)).toInt().coerceIn(2, 4)
    val hours = f.hoursFrom(t).drop(1).take(count)
    return column(
        within(chord(high * 0.09f) * 0.94f, line(place.name, Typography.TITLE_SMALL)),
        line(units.temp(now.temp), digits),
        *lines.toTypedArray(),
        spacer(height = dp(4f)),
        row(
            *hours.map { h ->
                column(
                    line(units.hour(f.at(h.time)).replace(" ", ""), Typography.BODY_SMALL),
                    symbol(h.code, h.day, 20f, paints),
                    line(units.temp(h.temp), Typography.LABEL_SMALL),
                    width = dp(minOf(shelf / count, 38 * letters)), horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                )
            }.toTypedArray(),
            modifier = LayoutModifier.background(SHELF.argb).clip(panel / 2).padding(start = SIDE, top = 4f, end = SIDE, bottom = 6f),
        ),
        horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
    )
}

/** Lets the hours stand out from the hills. */
private const val SHELF = 0x66000000
private const val SIDE = 9f

/** Between the days, at the ends of each, and for the symbol of its weather. */
private const val GAP = 2f
private const val END = 7f
private const val SYMBOL = 20f

private fun MaterialScope.days(place: Place, f: Forecast, t: Instant, paints: Paints): LayoutElement {
    val units = paints.known.units
    val high = high
    val row = maxOf(if (wide >= 210) 28f else 25f, 18 * letters + 4)
    val head = 18 * letters
    // The day, its chance of rain, the lowest and the highest temperature: as wide as the longest of them.
    val narrow = listOf(40f, 32f, 29f, 29f).map { it * letters }
    val rest = SYMBOL + 2 * END
    /** How wide the last of so many rows can be. */
    fun room(count: Int) = shelf((high + head + count * row - GAP) / 2, row - GAP)
    // Without the chances if the letters are so large that they do not fit.
    val chances = room(3) >= narrow.sum() + rest
    val needed = if (chances) narrow.sum() else narrow.sum() - narrow[1]
    val count = (5 downTo 1).first { it == 1 || room(it) >= needed + rest }
    val widths = ((room(count) - rest) / needed).coerceIn(1f, 1.12f).let { more -> narrow.map { it * more } }
    val days = f.daysFrom(t, count)
    return box(
        column(
            box(within(chord((high - head - count * row) / 2 + 3) * 0.94f, line(place.name, Typography.TITLE_SMALL, paints.colors.primary)), height = dp(head), verticalAlignment = VERTICAL_ALIGN_TOP),
            *days.map { d ->
                fun cell(width: Float, align: Int, content: LayoutElement) = box(content, width = dp(width), height = dp(row - GAP), horizontalAlignment = align, verticalAlignment = VERTICAL_ALIGN_CENTER)
                row(
                    *listOfNotNull(
                        cell(widths[0], HORIZONTAL_ALIGN_START, line(DayWords.short(f, d, t).first, Typography.LABEL_SMALL, paints.colors.onSurface)),
                        cell(SYMBOL, HORIZONTAL_ALIGN_CENTER, symbol(d.code, true, if (wide >= 210) 20f else 18f, paints)),
                        if (chances) cell(widths[1], HORIZONTAL_ALIGN_END, line(d.chance?.takeIf { it >= 10 }?.let { "$it%" }.orEmpty(), Typography.BODY_SMALL, paints.glyphs.rain)) else null,
                        cell(widths[2], HORIZONTAL_ALIGN_END, line(units.temp(d.low), Typography.LABEL_SMALL, paints.colors.onSurfaceVariant)),
                        cell(widths[3], HORIZONTAL_ALIGN_END, line(units.temp(d.high), Typography.LABEL_SMALL, paints.colors.onSurface)),
                    ).toTypedArray(),
                    verticalAlignment = VERTICAL_ALIGN_CENTER,
                    modifier = LayoutModifier.background(paints.colors.surfaceContainer.toArgb().argb).clip(row / 2).padding(horizontal = END, vertical = 0f),
                )
            }.flatMap { listOf(it, spacer(height = dp(GAP))) }.dropLast(1).toTypedArray(),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
        ),
        width = expand(), height = expand(), horizontalAlignment = HORIZONTAL_ALIGN_CENTER, verticalAlignment = VERTICAL_ALIGN_CENTER,
    )
}

private fun MaterialScope.radar(place: Place, time: String, credit: String, inks: Inks, picture: ImageResource): LayoutElement = box(
    image(picture, "radar", expand(), expand()),
    box(
        column(
            within(chord(high * 0.09f) * 0.94f, line(place.name, Typography.TITLE_SMALL, inks.words)), line(time, Typography.LABEL_SMALL, inks.words),
            modifier = LayoutModifier.padding(top = high * 0.08f, start = 0f, end = 0f, bottom = 0f), horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
        ),
        width = expand(), height = expand(), horizontalAlignment = HORIZONTAL_ALIGN_CENTER, verticalAlignment = VERTICAL_ALIGN_TOP,
    ),
    box(
        // The last line has the least room, for the screen is round.
        box(within(chord(high * 0.1f) * 0.98f, line(credit, Typography.BODY_EXTRA_SMALL, inks.credit, most = 3)), modifier = LayoutModifier.padding(bottom = high * 0.1f, start = 0f, end = 0f, top = 0f)),
        width = expand(), height = expand(), horizontalAlignment = HORIZONTAL_ALIGN_CENTER, verticalAlignment = VERTICAL_ALIGN_BOTTOM,
    ),
    width = expand(), height = expand(),
)

/** What is shown as long as there is no place. */
private fun MaterialScope.invitation(open: ActionBuilders.LaunchAction): LayoutElement = primaryLayout(
    mainSlot = { text("Where are you?".layoutString, typography = Typography.TITLE_MEDIUM) },
    bottomSlot = { textEdgeButton(androidx.wear.protolayout.modifiers.clickable(open)) { text("Set up".layoutString) } },
)

private fun MaterialScope.waiting(place: Place, what: String): LayoutElement = box(
    column(
        within(wide * 0.7f, line(place.name, Typography.TITLE_MEDIUM)), spacer(height = dp(4f)),
        within(wide * 0.86f, text(what.layoutString, typography = Typography.BODY_MEDIUM, maxLines = 2)),
        horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
    ),
    width = expand(), height = expand(), horizontalAlignment = HORIZONTAL_ALIGN_CENTER, verticalAlignment = VERTICAL_ALIGN_CENTER,
)

/** The colors of the app in the roles that the tiles' Material has for them. */
private fun PhoneColors.forTiles() = ColorScheme(
    primary = primary.toArgb().argb, onPrimary = onPrimary.toArgb().argb, primaryContainer = primaryContainer.toArgb().argb, onPrimaryContainer = onPrimaryContainer.toArgb().argb,
    surfaceContainer = surfaceContainer.toArgb().argb, onSurface = onSurface.toArgb().argb, onSurfaceVariant = onSurfaceVariant.toArgb().argb, onBackground = onBackground.toArgb().argb,
)
