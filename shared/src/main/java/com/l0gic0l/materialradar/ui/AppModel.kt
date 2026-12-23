package com.l0gic0l.materialradar.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.radar.RadarEngine
import com.l0gic0l.materialradar.radar.RadarModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the screens share. It lives as long as the app's window, however often a phone is folded. */
@Stable
open class AppModel(
    private val web: Web,
    val weather: Weather,
    private val locator: Locator,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    val clock: () -> Instant = Instant::now,
    val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel(scope) {
    val radar = RadarModel(web, viewModelScope, weather, compute) { clock().epochSecond }

    /** A radar of its own for a small map, that lives as long as [scope]. However fast the large one is, this one takes its time. */
    fun smallRadar(scope: CoroutineScope) = RadarEngine(web, scope, compute, pace = 6f) { clock().epochSecond }

    val mayLocate get() = locator.allowed
    val mayFollow get() = locator.allowedInBackground

    /** While the phone looks for where it is. */
    var locating by mutableStateOf(false)
        private set

    /** Short messages for the bottom of the screen. */
    val messages = Channel<String>(Channel.BUFFERED)

    fun say(text: String) { messages.trySend(text) }

    fun prefs(change: UiPrefs.() -> UiPrefs) = weather.setPrefs(change)
    fun radarPrefs(change: RadarPrefs.() -> RadarPrefs) = weather.setPrefs { copy(radar = radar.change()) }

    /** Finds the phone and shows the weather there. The permission has to be there already. */
    fun locate(then: (Place) -> Unit = {}) {
        if (locating) return
        locating = true
        viewModelScope.launch {
            try {
                val at = locator.find()
                if (at == null) {
                    say("Could not find where you are. Is location switched on?")
                    return@launch
                }
                val place = weather.nameOf(at, locator::name).copy(id = Place.HERE)
                weather.setHere(place)
                weather.select(Place.HERE)
                then(place)
                weather.refresh(place)
            } finally {
                locating = false
            }
        }
    }

    /** Keeps the chosen place up to date for as long as the app is in front, and its place that of the phone, if that is followed. */
    suspend fun stayCurrent() {
        viewModelScope.launch {
            weather.follow(locator)
            weather.state.value.here?.let { weather.refresh(it) }
        }
        while (true) {
            val place = weather.state.value.current
            if (place != null) refresh(place).join()
            // A connection may be back any moment, while a service that is busy is better left alone.
            delay(if (place != null && weather.status.value[place.id]?.problem == Problem.OFFLINE) 15_000 else 60_000)
        }
    }

    fun refresh(force: Boolean = false) = viewModelScope.launch { weather.refreshAll(force) }

    /** Goes on when the page is left or the phone is folded in the meantime. */
    fun refresh(place: Place, force: Boolean = false) = viewModelScope.launch { weather.refresh(place, force) }
}
