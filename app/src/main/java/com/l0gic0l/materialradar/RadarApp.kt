package com.l0gic0l.materialradar

import android.app.Application
import android.content.Context
import com.l0gic0l.materialradar.data.Http
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.PhoneLocator
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.work.Background
import com.l0gic0l.materialradar.work.Gadgets
import com.l0gic0l.materialradar.work.Notifier
import com.l0gic0l.materialradar.work.Schedule
import com.l0gic0l.materialradar.map.LibreMap
import com.l0gic0l.materialradar.widget.RadarPictures
import com.l0gic0l.materialradar.widget.Widgets
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What there is one of: the weather and the network, for the screens, the widgets and the background updates alike. */
open class RadarApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    open val web: Web by lazy { Http(cacheDir) }
    private val store by lazy { Store(filesDir) }
    val weather by lazy { Weather(web, store, scope) }
    val locator: Locator by lazy { PhoneLocator(this) }
    internal open val radars by lazy { RadarPictures(File(cacheDir, "widgets"), web, { style, view, scale -> withContext(Dispatchers.Main) { LibreMap(this@RadarApp).still(style, view, scale) } }) }
    val gadgets by lazy { Gadgets(this, weather) }
    val background by lazy { Background(this, weather, locator, store, gadgets) }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        Notifier(this).introduce()
        scope.launch { weather.state.map { Schedule.every(it, Widgets.playsRadar(this@RadarApp)) to it.prefs.wifiOnly }.distinctUntilChanged().collect { (minutes, wifiOnly) -> Schedule.set(this@RadarApp, minutes, wifiOnly) } }
        scope.launch { weather.state.map { it.pages.take(2) }.distinctUntilChangedBy { p -> p.map { it.id to it.name } }.collect { Shortcuts.publish(this@RadarApp, it) } }
        // While the app is in use, the widgets and the watch follow what it learns and what is changed in it.
        scope.launch { combine(weather.state.map { listOf(it.prefs, it.pages, it.widgets) }.distinctUntilChanged(), weather.reports) { s, r -> s to r }.drop(1).debounce(1500).collect { gadgets.send(); Widgets.refresh(this@RadarApp) } }
    }

    companion object {
        fun of(context: Context) = context.applicationContext as RadarApp
    }
}
