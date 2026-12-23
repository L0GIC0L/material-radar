package com.l0gic0l.materialradar

import android.app.Application
import android.content.Context
import com.l0gic0l.materialradar.data.Http
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.PhoneLocator
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What there is one of: the weather and the network, for the screens, the widgets and the background updates alike. */
class RadarApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val web: Web by lazy { Http(cacheDir) }
    val weather by lazy { Weather(web, Store(filesDir), scope) }
    val locator: Locator by lazy { PhoneLocator(this) }

    override fun onCreate() {
        super.onCreate()
        scope.launch { weather.state.map { it.pages.take(2) }.distinctUntilChangedBy { p -> p.map { it.id to it.name } }.collect { Shortcuts.publish(this@RadarApp, it) } }
    }

    companion object {
        fun of(context: Context) = context.applicationContext as RadarApp
    }
}
