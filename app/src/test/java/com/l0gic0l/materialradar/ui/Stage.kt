package com.l0gic0l.materialradar.ui

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.adaptive.LocalFold
import com.l0gic0l.materialradar.ui.adaptive.LocalRoom
import com.l0gic0l.materialradar.ui.adaptive.roomFor
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.work.GadgetWeather
import com.l0gic0l.materialradar.work.Gadgets
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.robolectric.Shadows.shadowOf

const val GADGETBRIDGE = "nodomain.freeyourgadget.gadgetbridge"

/** Puts an app on the phone that waits for broadcasts of [action]. */
fun pretendApp(id: String, name: String, action: String = GadgetWeather.ACTION) {
    val phone = shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager)
    phone.installPackage(PackageInfo().apply { packageName = id; applicationInfo = ApplicationInfo().apply { packageName = id; nonLocalizedLabel = name } })
    val receiver = ComponentName(id, "$id.Receiver")
    phone.addReceiverIfNotPresent(receiver)
    phone.addIntentFilterForReceiver(receiver, IntentFilter(action))
}

/** The whole app on recorded data, at the time of the recordings. */
fun modelOf(folder: File, prefs: UiPrefs = UiPrefs(dynamicColor = false), web: Web? = null, places: List<Place> = listOf(home, away, far), at: Instant = Fixtures.recorded, clock: () -> Instant = { at }): AppModel {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val source = web ?: StormWeb { clock().epochSecond }
    val weather = Weather(source, Store(folder), scope, Dispatchers.Main.immediate, clock)
    weather.setPrefs { prefs }
    places.forEach(weather::addPlace)
    places.firstOrNull()?.let { weather.select(it.id) }
    val gadgets = Gadgets(ApplicationProvider.getApplicationContext(), weather, Dispatchers.Main.immediate, clock)
    return AppModel(source, weather, StandInLocator(), gadgets, scope, Dispatchers.Main.immediate, clock, Fixtures.zone)
}

/** The theme, the fold and the stand-in map around [content], as the app sets them up. */
@Composable
fun Stage(prefs: UiPrefs, fold: Fold = Fold(), map: MapHost = StandInMap(), content: @Composable () -> Unit) {
    RadarTheme(prefs) {
        androidx.compose.foundation.layout.BoxWithConstraints {
            CompositionLocalProvider(LocalFold provides fold, LocalRoom provides roomFor(maxWidth, maxHeight, fold), LocalMapHost provides map) { content() }
        }
    }
}
