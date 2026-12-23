package com.l0gic0l.materialradar.wear

import android.app.Application
import android.content.Context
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What there is one of: the weather and the network, for the app, its tiles and its complications alike. */
open class WatchApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Watches have less room, and what they fetch often comes through the phone. */
    open val web: Web by lazy { Http(cacheDir, room = 48L shl 20) }
    val weather by lazy { Weather(web, Store(filesDir, FIRST), scope) }
    val locator: Locator by lazy { PhoneLocator(this) }

    companion object {
        fun of(context: Context) = context.applicationContext as WatchApp

        /** What a new watch starts with: a radar of fewer pictures, and updates that are easy on the battery. */
        private val FIRST = AppState(UiPrefs(refreshMinutes = 60, radar = RadarPrefs(step = LoopStep.COARSE, ahead = LookAhead.SHORT)))
    }
}
