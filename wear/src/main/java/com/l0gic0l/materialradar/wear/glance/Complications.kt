package com.l0gic0l.materialradar.wear.glance

import android.app.PendingIntent
import android.graphics.drawable.Icon
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.ui.weather.GlyphColors
import com.l0gic0l.materialradar.ui.weather.UvLevel
import com.l0gic0l.materialradar.ui.weather.weatherPicture
import com.l0gic0l.materialradar.wear.MainActivity
import com.l0gic0l.materialradar.wear.R
import com.l0gic0l.materialradar.wear.WatchApp
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a complication says: in a few letters, in a line and aloud; and where that is between two ends, for those that draw a scale. */
internal class Saying(
    val icon: Icon,
    val short: String,
    /** What the few letters are about, if there is room for that. */
    val about: String?,
    val line: String,
    val aboveLine: String?,
    val aloud: String,
    val value: Double = 0.0,
    val from: Double = 0.0,
    val to: Double = 1.0,
)

/**
 * A piece of the weather for the watch face. The answer always comes at once, from what is known, and for half a
 * day, hour by hour. What has become old is fetched after that. A tap opens the place, on the [radar] if that tells more.
 */
abstract class WeatherSource internal constructor(private val types: Set<ComplicationType>, private val radar: Boolean = false) : SuspendingTimelineComplicationDataSourceService() {
    /** What there is to say about [place] at [t]; null if the forecast does not know. */
    internal abstract fun saying(place: Place, f: Forecast, t: Instant, units: Units): Saying?

    /** An example, for the list to choose from. */
    internal abstract fun example(units: Units): Saying

    @get:DrawableRes internal abstract val icon: Int

    internal fun picture(@DrawableRes id: Int = icon): Icon = Icon.createWithResource(this, id)

    final override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? = withContext(Dispatchers.Default) {
        val known = WatchApp.of(this@WeatherSource).known()
        if (known.stale) Refresh.ask(this@WeatherSource)
        val f = known.report?.forecast
        val place = known.place
        fun say(at: Instant) = if (place == null || f == null) null else saying(place, f, at, known.units)
        fun data(s: Saying) = data(request.complicationType, s, tap(place))
        val now = say(known.now) ?: nothing(if (place == null) "Tap to add a place" else if (f == null) "No weather yet" else "Not in this forecast")
        val hours = f?.hoursAhead(known.now, HOURS).orEmpty().mapIndexedNotNull { i, span ->
            say(if (i == 0) span.start else span.middle)?.let(::data)?.let { TimelineEntry(TimeInterval(span.start, span.end), it) }
        }
        data(now)?.let { ComplicationDataTimeline(it, hours) }
    }

    final override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type, example(WatchApp.of(this).known().units), null)

    private fun nothing(why: String) = Saying(picture(), "--", null, why, null, why)

    private fun tap(place: Place?): PendingIntent =
        PendingIntent.getActivity(this, if (radar) 1 else 0, MainActivity.intent(this, radar && place != null, place?.id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun data(type: ComplicationType, s: Saying, tap: PendingIntent?): ComplicationData? {
        if (type !in types) return null
        fun text(words: String) = PlainComplicationText.Builder(words).build()
        val icon = MonochromaticImage.Builder(s.icon).build()
        val aloud = text(s.aloud)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(s.short), aloud).setTitle(s.about?.let(::text)).setMonochromaticImage(icon).setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(s.line), aloud).setTitle(s.aboveLine?.let(::text)).setMonochromaticImage(icon).setTapAction(tap).build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(s.value.coerceIn(s.from, s.to).toFloat(), s.from.toFloat(), s.to.toFloat(), aloud).setText(text(s.short)).setTitle(s.about?.let(::text)).setMonochromaticImage(icon).setTapAction(tap).build()
            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(icon, aloud).setTapAction(tap).build()
            else -> null
        }
    }

    private companion object { const val HOURS = 12 }
}

/** How warm it is, between the lowest and the highest temperature of the day, with the symbol of the weather. */
class TemperatureSource : WeatherSource(setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE, ComplicationType.MONOCHROMATIC_IMAGE)) {
    override val icon get() = R.drawable.ic_temperature

    override fun saying(place: Place, f: Forecast, t: Instant, units: Units): Saying {
        val now = f.nowAt(t)
        val day = f.daysFrom(t, 1).firstOrNull()
        val (high, low) = day?.let { bounds(now, it) } ?: (null to null)
        return say(units, spoken(place, now, day, units), now.temp, now.code, now.day, high, low)
    }

    override fun example(units: Units) = say(units, "Temperature", 21.0, 2, true, 24.0, 13.0)

    private fun say(units: Units, aloud: String, temp: Double, code: Int, day: Boolean, high: Double?, low: Double?): Saying {
        val (from, to) = (low ?: (temp - 5)) to (high ?: (temp + 5))
        return Saying(
            Icon.createWithBitmap(weatherPicture(code, day, WHITE, PIXELS).asAndroidBitmap()), units.temp(temp), null,
            "${units.temp(temp)} ${Condition.of(code).label(day)}", if (high != null && low != null) "↑${units.temp(high)} ↓${units.temp(low)}" else null,
            aloud, units.temp.of(temp), units.temp.of(from), units.temp.of(to).coerceAtLeast(units.temp.of(from) + 1),
        )
    }

    private companion object {
        /** The watch face colors it. */
        val WHITE = Color.White.let { GlyphColors(it, it, it, it, it, it, it, it, line = true) }
        const val PIXELS = 48
    }
}

/** How likely rain or snow is within half a day. */
class RainSource : WeatherSource(setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE), radar = true) {
    override val icon get() = R.drawable.ic_rain

    override fun saying(place: Place, f: Forecast, t: Instant, units: Units): Saying? {
        val hour = f.wettestAhead(t) ?: return null
        val kind = if (Condition.of(hour.code).sky == Sky.SNOW) "snow" else "rain"
        return say(kind, hour.chance!!, "${place.name}: chance of $kind in the next 12 hours ${hour.chance}%")
    }

    override fun example(units: Units) = say("rain", 40, "Chance of rain")

    private fun say(kind: String, chance: Int, aloud: String) = Saying(picture(), "$chance%", null, "$chance%, next 12 h", kind.replaceFirstChar(Char::uppercase), aloud, chance.toDouble(), 0.0, 100.0)
}

/** How strong the sun burns. */
class SunSource : WeatherSource(setOf(ComplicationType.SHORT_TEXT, ComplicationType.RANGED_VALUE)) {
    override val icon get() = R.drawable.ic_sun

    override fun saying(place: Place, f: Forecast, t: Instant, units: Units): Saying? = f.nowAt(t).uv?.let { say(it, "${place.name}: UV index ${it.roundToInt()}, ${UvLevel.of(it).label.lowercase()}") }

    override fun example(units: Units) = say(4.0, "UV index")

    private fun say(uv: Double, aloud: String) = Saying(picture(), "${uv.roundToInt()}", "UV", "UV index ${uv.roundToInt()}", null, aloud, uv, 0.0, 11.0)
}

/** How strong the wind is, and where it comes from. */
class WindSource : WeatherSource(setOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT)) {
    override val icon get() = R.drawable.ic_wind

    override fun saying(place: Place, f: Forecast, t: Instant, units: Units): Saying = f.nowAt(t).let { now -> say(units, now.wind, now.windFrom, now.gust) { "${place.name}: wind $it" } }

    override fun example(units: Units) = say(units, 4.0, 270, 7.0) { "Wind" }

    private fun say(units: Units, wind: Double, from: Int, gust: Double?, aloud: (String) -> String): Saying {
        val point = compass(from.toDouble())
        val gusts = gust?.let { ", gusts ${units.speed.of(it).roundToInt()}" }.orEmpty()
        return Saying(picture(), "${units.speed.of(wind).roundToInt()}", units.speed.label, "${units.speed(wind)} $point$gusts", null, aloud("${units.speed(wind)} from $point$gusts"))
    }
}
