package com.l0gic0l.materialradar.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.l0gic0l.materialradar.MainActivity
import com.l0gic0l.materialradar.R
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.data.Severity
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.work.Schedule
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The radar around a place, playing its last hour. */
class RadarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = coroutineScope {
        val app = RadarApp.of(context)
        val number = GlanceAppWidgetManager(context).getAppWidgetId(id)
        // Read here, once for all the sizes in which the content is drawn: Android counts what they share only once.
        val strips = app.radars.made.map { app.radars.read(number) }.stateIn(this)
        provideContent {
            val state by app.weather.state.collectAsState()
            val reports by app.weather.reports.collectAsState()
            val strip by strips.collectAsState()
            val setup = state.widgets[number] ?: WidgetSetup()
            val place = state.placeOf(setup)
            val now = remember(state, reports, strip) { Instant.now() }
            RadarWidgetContent(Facts(place, place?.let { reports[it.id] }, state.prefs, state.prefs.units(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context)), setup, now), strip)
        }
    }
}

class RadarWidgetReceiver : Receiver() {
    override val glanceAppWidget = RadarWidget()

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, number: Int, options: Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, number, options)
        // It may have become larger than its pictures.
        Schedule.now(context)
    }
}

@Composable
internal fun RadarWidgetContent(facts: Facts, strip: Strip?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val inks = inks(facts.prefs)
    // The map cannot change by itself as night falls, so what lies on it must not either.
    val scheme = if (strip?.dark ?: context.night) inks.dark else inks.light
    fun ink(pick: ColorScheme.() -> Color) = ColorProvider(scheme.pick())
    val place = facts.place
    val newest = strip?.frames?.lastOrNull()?.let { Instant.ofEpochSecond(it.time) }
    val time = newest?.let { if (Duration.between(it, facts.now).toMinutes() > 60) Words.age(it, facts.now).removePrefix("Updated ") else null }
    val says = if (place == null) "Tap to add a place" else "Radar around ${place.name}" + (newest?.let { ", ${facts.units.time(it.atZone(ZoneId.systemDefault()))}" } ?: "")

    Box(GlanceModifier.fillMaxSize().ground(ink { surfaceContainer }).clickable(actionStartActivity(MainActivity.intent(context, if (place == null) "search" else "radar", place?.id))).semantics { contentDescription = says }, Alignment.Center) {
        if (place != null) strip?.map?.let { Image(ImageProvider(it), null, GlanceModifier.fillMaxSize(), ContentScale.Crop) }
        if (place == null || newest == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = GlanceModifier.padding(12.dp)) {
                Image(ImageProvider(R.drawable.ic_radar), null, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(ink { primary }))
                Spacer(GlanceModifier.height(6.dp))
                Chip(ink { surfaceContainer }) { Text(if (place == null) says else if (strip == null) "The radar is on its way" else "No radar right now", style = words(ink { onSurface }, 13f, align = TextAlign.Center)) }
            }
        } else {
            val pictures = remember(strip, facts.setup.loop, scheme, time, facts.units) {
                val frames = strip.frames.map { it.picture to (time ?: facts.units.time(Instant.ofEpochSecond(it.time).atZone(ZoneId.systemDefault()))) }
                loop(context, frames, scheme.surfaceContainer.toArgb(), scheme.onSurface.toArgb())
            }
            AndroidRemoteViews(pictures, GlanceModifier.fillMaxSize())
            Box(contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(14.dp))
                Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(9.dp), colorFilter = ColorFilter.tint(ink { primary }))
            }
            if (size.width >= 230.dp && size.height >= 110.dp) Box(GlanceModifier.fillMaxSize().padding(10.dp), Alignment.BottomEnd) {
                Chip(ink { surfaceContainer.copy(alpha = 0.8f) }, 6f, 2f) { Text("${BaseMap.credit(facts.prefs.radar.map).replace("© OpenMapTiles ", "")}, ${strip.credit}", style = words(ink { onSurfaceVariant }, 9f), maxLines = 1) }
            }
        }
        if (place != null) Box(GlanceModifier.fillMaxSize().padding(6.dp), Alignment.TopStart) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.defaultWeight().padding(start = 4.dp)) { Title(facts, scheme, size.width.value - 56) }
                Box(GlanceModifier.size(40.dp).clickable(actionRunCallback<RefreshNow>()).semantics { contentDescription = "Refresh" }, Alignment.Center) {
                    Chip(ink { surfaceContainer }, 6f, 6f) { Image(ImageProvider(R.drawable.ic_refresh), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(ink { onSurface })) }
                }
            }
        }
    }
}

/** The name of the place, or the warning that is in force there. */
@Composable
private fun Title(facts: Facts, scheme: ColorScheme, room: Float) {
    val alert = facts.report?.alerts?.firstOrNull { it.activeAt(facts.now) && it.severity <= Severity.SEVERE }
    if (alert == null) {
        Chip(ColorProvider(scheme.surfaceContainer)) { Text(facts.place?.name.orEmpty(), style = words(ColorProvider(scheme.onSurface), 13f, bold = true), maxLines = 1) }
    } else {
        val letters = LocalContext.current.fitting(alert.event, room - 40)
        Chip(ColorProvider(scheme.errorContainer)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_warning), if (letters == null) alert.event else null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(ColorProvider(scheme.onErrorContainer)))
                Text(if (letters != null) alert.event else facts.place?.name.orEmpty(), GlanceModifier.padding(start = 4.dp), words(ColorProvider(scheme.onErrorContainer), letters ?: 13f, bold = true), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Chip(color: ColorProvider, wide: Float = 10f, high: Float = 5f, content: @Composable () -> Unit) =
    Box(GlanceModifier.background(color).cornerRadius(13.dp).padding(wide.dp, high.dp), Alignment.Center, content)

/**
 * The [frames], one after the other. The newest comes first, so that it is there at once and also where nothing may
 * move, and stays a little longer than the others.
 */
internal fun loop(context: Context, frames: List<Pair<android.graphics.Bitmap, String>>, ground: Int, ink: Int): RemoteViews {
    fun frame(f: Pair<android.graphics.Bitmap, String>) = RemoteViews(context.packageName, R.layout.widget_frame).apply {
        setImageViewBitmap(R.id.picture, f.first)
        setInt(R.id.chip, "setColorFilter", ground)
        setTextViewText(R.id.time, f.second)
        setTextColor(R.id.time, ink)
    }
    if (frames.size < 2) return frame(frames.single())
    return RemoteViews(context.packageName, R.layout.widget_loop).apply {
        removeAllViews(R.id.loop)
        for (f in listOf(frames.last()) + frames + frames.last()) addView(R.id.loop, frame(f))
    }
}
