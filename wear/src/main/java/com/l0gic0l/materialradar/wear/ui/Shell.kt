package com.l0gic0l.materialradar.wear.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeSource
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalUnits

/** What a tile or a complication opens the app for. */
data class Opening(val radar: Boolean = false, val place: String? = null)

/** The ways from page to page. Swiping from the left goes back. */
@Stable
internal class Ways(private val nav: NavHostController) {
    /** To the page of the weather, wherever one is. */
    fun home() { nav.popBackStack(WEATHER, false) }
    fun back() { nav.popBackStack() }

    fun radar() = go(RADAR)
    fun there() = go(THERE)
    fun layers() = go(LAYERS)
    fun hours(of: Place) = go("hours", of.id)
    fun days(of: Place) = go("days", of.id)
    fun day(of: Place, day: Day) = go("day", of.id, "${day.time}")
    fun warning(of: Place?, a: Alert) = go("warning", of?.id ?: THERE, a.key)
    fun places() = go(PLACES)
    fun place(it: Place) = go("place", it.id)
    fun search(name: String) = go("search", name)
    fun settings() = go(SETTINGS)
    fun choice(of: Choices) = go("choice", of.name)
    fun about() = go(ABOUT)

    private fun go(vararg parts: String) = nav.navigate(parts.joinToString("/") { Uri.encode(it) }) { launchSingleTop = true }

    companion object {
        const val WEATHER = "weather"
        const val RADAR = "radar"
        const val THERE = "there"
        const val LAYERS = "layers"
        const val PLACES = "places"
        const val SETTINGS = "settings"
        const val ABOUT = "about"
    }
}

/** Watches leave out AM and PM. */
internal fun String.withoutHalf() = removeSuffix(" AM").removeSuffix(" PM")

/** The time as the rest of the app has it. */
internal class AppTime(private val app: AppModel) : TimeSource {
    @Composable
    override fun currentTime(): String = LocalUnits.current.time(rememberNow(app.clock).atZone(app.zone)).withoutHalf()
}

/** The whole app. [opening] is what it was opened for, until that has been done. */
@Composable
fun WatchShell(app: AppModel, maps: MapHost?, opening: MutableState<Opening?>) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    WatchTheme(state.prefs) {
        CompositionLocalProvider(LocalMapHost provides maps) {
            val time = remember(app) { AppTime(app) }
            AppScaffold(timeText = { TimeText(timeSource = time) }) { Pages(app, state.prefs.startOnRadar, opening) }
        }
    }
}

@Composable
private fun Pages(app: AppModel, startOnRadar: Boolean, opening: MutableState<Opening?>) {
    val nav = rememberSwipeDismissableNavController()
    val ways = remember(nav) { Ways(nav) }
    val locate = rememberLocate(app)
    val find = rememberFind { ways.search(it) }
    var begun by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(opening.value) {
        val first = !begun
        begun = true
        val o = opening.value ?: if (first && startOnRadar) Opening(radar = true) else return@LaunchedEffect
        opening.value = null
        o.place?.let { id -> if (app.weather.state.value.pages.any { it.id == id }) app.weather.select(id) }
        ways.home()
        if (o.radar) {
            if (o.place != null) app.weather.state.value.current?.let(app.radar::go)
            ways.radar()
        }
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) { for (m in app.messages) Toast.makeText(context, m, Toast.LENGTH_LONG).show() }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(app, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { app.stayCurrent() } }

    SwipeDismissableNavHost(nav, Ways.WEATHER) {
        composable(Ways.WEATHER) { WeatherPage(app, ways, locate, find) }
        composable("hours/{place}") { e -> HoursPage(app, e.arguments?.getString("place")) }
        composable("days/{place}") { e -> DaysPage(app, e.arguments?.getString("place"), ways) }
        composable("day/{place}/{day}") { e -> DayPage(app, e.arguments?.getString("place"), e.arguments?.getString("day")?.toLongOrNull()) }
        composable("warning/{place}/{key}") { e -> WarningPage(app, e.arguments?.getString("place"), e.arguments?.getString("key")) }
        composable(Ways.RADAR) { RadarPage(app, ways) }
        composable(Ways.THERE) { TherePage(app, ways) }
        composable(Ways.LAYERS) { LayersPage(app, ways) }
        composable(Ways.PLACES) { PlacesPage(app, ways, locate, find) }
        composable("place/{place}") { e -> PlacePage(app, e.arguments?.getString("place"), ways) }
        composable("search/{name}") { e -> SearchPage(app, e.arguments?.getString("name").orEmpty(), ways, find) }
        composable(Ways.SETTINGS) { SettingsPage(app, ways) }
        composable("choice/{of}") { e -> ChoicePage(app, Choices.entries.firstOrNull { it.name == e.arguments?.getString("of") }) }
        composable(Ways.ABOUT) { AboutPage(app) }
    }
}
