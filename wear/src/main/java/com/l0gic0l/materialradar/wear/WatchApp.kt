package com.l0gic0l.materialradar.wear

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Http
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.PhoneLocator
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.LibreMap
import com.l0gic0l.materialradar.radar.Viewport
import com.l0gic0l.materialradar.wear.glance.DaysTile
import com.l0gic0l.materialradar.wear.glance.RadarTile
import com.l0gic0l.materialradar.wear.glance.RainSource
import com.l0gic0l.materialradar.wear.glance.SunSource
import com.l0gic0l.materialradar.wear.glance.TemperatureSource
import com.l0gic0l.materialradar.wear.glance.WeatherTile
import com.l0gic0l.materialradar.wear.glance.WindSource
import com.l0gic0l.materialradar.widget.RadarPictures
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What there is one of: the weather and the network, for the app, its tiles and its complications alike. */
open class WatchApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Watches have less room, and what they fetch often comes through the phone. */
    open val web: Web by lazy { Http(cacheDir, room = 48L shl 20) }
    val weather by lazy { Weather(web, Store(filesDir, FIRST), scope, clock = ::clock) }
    val locator: Locator by lazy { PhoneLocator(this) }

    /** The picture on the radar tile. */
    internal val radars by lazy { RadarPictures(File(cacheDir, "tile"), web, ::map, clock = { clock().epochSecond }) }

    /** What tiles and complications were last told to show. */
    private var told: List<Any?> = emptyList()

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        told = toShow()
        // While the app is in use, tiles and complications follow what it learns and what is changed in it.
        scope.launch { combine(weather.state, weather.reports, radars.made) { _, _, _ -> }.debounce(1500).collect { tell() } }
    }

    /** Has tiles and complications drawn again if there is anything new for them. */
    @Synchronized
    fun tell() {
        val new = toShow()
        if (new == told) return
        told = new
        redraw()
    }

    private fun toShow(): List<Any?> = weather.state.value.let { s -> s.pages.firstOrNull().let { listOf(it, s.prefs, weather.reports.value[it?.id], radars.made.value) } }

    open fun clock(): Instant = Instant.now()

    /** Those that are not in use are not drawn. */
    protected open fun redraw() {
        val tiles = TileService.getUpdater(this)
        for (tile in listOf(WeatherTile::class.java, DaysTile::class.java, RadarTile::class.java)) tiles.requestUpdate(tile)
        for (source in listOf(TemperatureSource::class.java, RainSource::class.java, SunSource::class.java, WindSource::class.java)) ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, source)).requestUpdateAll()
    }

    protected open suspend fun map(style: String, view: Viewport, scale: Float): Bitmap? = withContext(Dispatchers.Main) { LibreMap(this@WatchApp).still(style, view, scale) }

    companion object {
        fun of(context: Context) = context.applicationContext as WatchApp

        /** What a new watch starts with: a radar of fewer pictures, and updates that are easy on the battery. */
        private val FIRST = AppState(UiPrefs(refreshMinutes = 60, radar = RadarPrefs(step = LoopStep.COARSE, ahead = LookAhead.SHORT)))
    }
}
