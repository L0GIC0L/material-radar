package com.l0gic0l.materialradar.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.map.MapColors
import com.l0gic0l.materialradar.map.Pin
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.ui.theme.isDark
import com.l0gic0l.materialradar.ui.theme.schemeOf
import com.l0gic0l.materialradar.work.Schedule

/** The widgets on the home screen as a whole. */
object Widgets {
    /** Draws every widget anew, after bringing the pictures of the radar up to date; with [force] even if they are only minutes old. */
    suspend fun refresh(context: Context, force: Boolean = false) {
        if (numbers(context, WeatherWidgetReceiver::class.java).isNotEmpty()) WeatherWidget().updateAll(context)
        val radars = numbers(context, RadarWidgetReceiver::class.java)
        if (radars.isEmpty()) return
        val app = RadarApp.of(context)
        val state = app.weather.state.value
        for (n in radars) sceneOf(context, state, n)?.let { app.radars.make(n, it, context.resources.displayMetrics.density, limit(context), force) }
        RadarWidget().updateAll(context)
    }

    /** Whether one of them needs new pictures all the time. */
    fun playsRadar(context: Context): Boolean = numbers(context, RadarWidgetReceiver::class.java).isNotEmpty()

    /** Asks the home screen to take one; false if it does not take any this way. */
    fun offer(context: Context, radar: Boolean): Boolean {
        val home = AppWidgetManager.getInstance(context) ?: return false
        return home.isRequestPinAppWidgetSupported && home.requestPinAppWidget(ComponentName(context, if (radar) RadarWidgetReceiver::class.java else WeatherWidgetReceiver::class.java), null, null)
    }

    private fun numbers(context: Context, of: Class<*>): IntArray = AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, of)) ?: IntArray(0)

    /** Android allows the pictures of a widget one and a half screens. A foldable may have counted its smaller one. */
    internal fun limit(context: Context): Long = context.resources.displayMetrics.let { minOf(6L * it.widthPixels * it.heightPixels, 12_000_000L) }
}

/** What widget [number] shows, large enough for both ways to hold the phone; null without a place. */
internal fun sceneOf(context: Context, state: AppState, number: Int): Scene? {
    val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(number)
    fun size(key: String, usual: Int) = options.getInt(key).let { if (it > 0) it else usual }.coerceIn(100, 700)
    return sceneOf(context, state, state.widgets[number] ?: WidgetSetup(), size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 380), size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 260))
}

internal fun sceneOf(context: Context, state: AppState, setup: WidgetSetup, width: Int, height: Int): Scene? {
    val place = state.placeOf(setup) ?: return null
    val prefs = state.prefs
    val dark = prefs.isDark(context.night)
    val s = schemeOf(context, prefs, context.night)
    val map = prefs.radar.map
    val style = BaseMap.json(map, MapColors.of(map, dark, s.surface.toArgb(), s.onSurface.toArgb(), s.primary.toArgb()), listOf(Pin(place.at, "place", place.name)))
    return Scene(place.at, setup.reach.zoom, width, height, setup.loop, dark, style, prefs.radar, Tones(s.primary.toArgb(), s.tertiary.toArgb(), s.error.toArgb(), dark))
}

internal val Context.night get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** What both kinds have in common: how they are set up is kept with the settings of the app. */
abstract class Receiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, numbers: IntArray) {
        super.onUpdate(context, manager, numbers)
        val weather = RadarApp.of(context).weather
        if (numbers.all { it in weather.state.value.widgets }) return
        weather.update { withWidgets(numbers.toList()) }
        Schedule.now(context)
    }

    override fun onDeleted(context: Context, numbers: IntArray) {
        super.onDeleted(context, numbers)
        val app = RadarApp.of(context)
        numbers.forEach(app.radars::forget)
        app.weather.update { withoutWidgets(numbers.toList()) }
    }

    override fun onRestored(context: Context, before: IntArray, after: IntArray) {
        super.onRestored(context, before, after)
        RadarApp.of(context).weather.update { renumbered(before.toList(), after.toList()) }
    }
}

/** The arrow in the corner of a widget. */
class RefreshNow : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RadarApp.of(context).weather.refreshAll(force = true)
        Widgets.refresh(context, force = true)
    }
}
