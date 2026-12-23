package com.l0gic0l.materialradar.ui

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.map.MapState
import com.l0gic0l.materialradar.radar.FakeRadar
import com.l0gic0l.materialradar.radar.Layer
import com.l0gic0l.materialradar.radar.Legends
import com.l0gic0l.materialradar.radar.MapWindow
import com.l0gic0l.materialradar.radar.Screen
import com.l0gic0l.materialradar.radar.Viewport
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.adaptive.LocalFold
import com.l0gic0l.materialradar.ui.adaptive.LocalRoom
import com.l0gic0l.materialradar.ui.adaptive.roomFor
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.work.GadgetWeather
import com.l0gic0l.materialradar.work.Gadgets
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.robolectric.Shadows.shadowOf

/** Without a graphics chip there is no MapLibre: a plain ground with the pictures of the radar where they belong. */
class StandInMap(private val land: Color = Color(0xFF1B2024), private val line: Color = Color(0xFF39424A)) : MapHost {
    private val pictures = mutableStateMapOf<Layer, Pair<Bitmap, MapWindow>>()

    @Composable
    override fun Map(state: MapState, visible: Boolean, modifier: Modifier) {
        val density = LocalDensity.current
        DisposableEffect(state) {
            state.onScreen(object : Screen {
                override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
                    if (picture == null || window == null) pictures.remove(layer) else pictures[layer] = picture.copy(Bitmap.Config.ARGB_8888, false) to window
                }
            })
            onDispose { state.onScreen(null) }
        }
        LaunchedEffect(state) {
            for (m in state.moves) {
                state.moved(state.eye.copy(center = m.at ?: state.eye.center, zoom = (m.zoom ?: state.eye.zoom) + m.by, bearing = if (m.north) 0.0 else state.eye.bearing))
                state.rested()
            }
        }
        Canvas(
            modifier.clipToBounds().onSizeChanged { state.sized(with(density) { DpSize(it.width.toDp(), it.height.toDp()) }) }
                .pointerInput(state) { detectTapGestures { p -> state.onTap(state.eye.fromScreen(p.x / this.density, p.y / this.density, size.width / this.density, size.height / this.density)) } },
        ) {
            drawRect(land)
            val w = size.width / this.density
            val h = size.height / this.density
            val a = FloatArray(2)
            val b = FloatArray(2)
            val c = state.eye.center
            for (i in -20..20) {
                state.eye.toScreen(LatLon(Math.floor(c.lat) - 20, Math.floor(c.lon) + i), w, h, a); state.eye.toScreen(LatLon(Math.floor(c.lat) + 20, Math.floor(c.lon) + i), w, h, b)
                drawLine(line, Offset(a[0], a[1]) * this.density, Offset(b[0], b[1]) * this.density, 1.5f)
                state.eye.toScreen(LatLon(Math.floor(c.lat) + i, c.lon - 20), w, h, a); state.eye.toScreen(LatLon(Math.floor(c.lat) + i, c.lon + 20), w, h, b)
                drawLine(line, Offset(a[0], a[1]) * this.density, Offset(b[0], b[1]) * this.density, 1.5f)
            }
            for (layer in Layer.entries) {
                val (picture, window) = pictures[layer] ?: continue
                state.eye.toScreen(LatLon(window.north, window.west), w, h, a)
                state.eye.toScreen(LatLon(window.south, window.east), w, h, b)
                drawImage(
                    picture.asImageBitmap(), dstOffset = IntOffset((a[0] * this.density).toInt(), (a[1] * this.density).toInt()),
                    dstSize = IntSize(((b[0] - a[0]) * this.density).toInt(), ((b[1] - a[1]) * this.density).toInt()), alpha = if (layer == Layer.RADAR) state.opacity else 1f,
                )
            }
        }
    }

    /** The styles in which still maps were asked for. */
    val stills = mutableListOf<String>()

    override suspend fun still(style: String, view: Viewport, density: Float): Bitmap? = Bitmap.createBitmap((view.width * density).toInt(), (view.height * density).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1B2024.toInt()); stills += style }
}

/** The recorded weather, and a line of storms that moves east over Pittsburgh, with snow in the north. [rain], if given, is what falls in each of the sixteen quarters of an hour that were recorded dry. */
class StormWeb(private val rain: String? = null, private val now: () -> Long) : Web {
    private val fake = FakeRadar(now)
    val asked = mutableListOf<String>()
    val down get() = fake.down

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        synchronized(asked) { asked += url }
        if (down.any { it in url }) return fake.bytes(url, maxAge)
        val file = when {
            "sbw" in url -> "overlays/warnings.json"
            "spcwatch" in url -> "overlays/watches.json"
            "nexrad_attr" in url -> "overlays/cells.json"
            "air-quality" in url -> "weather/air.json"
            "geocoding" in url -> "weather/places.json"
            "&models=ecmwf_ifs025,gfs" in url -> return MODELS.encodeToByteArray()
            "v1/forecast" in url -> return Fixtures.bytes("weather/forecast.json").decodeToString().let { if (rain == null) it else DRY.replaceFirst(it, "$1$rain") }.encodeToByteArray()
            "alerts/active" in url -> "weather/alerts.json"
            else -> null
        }
        if (file != null) return Fixtures.bytes(file)
        if ("/points/" in url) return """{"properties":{"relativeLocation":{"properties":{"city":"Pittsburgh","state":"PA"}}}}""".encodeToByteArray()
        val time = Regex("time=([^&]+)").find(url)?.groupValues?.get(1)?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() } ?: now()
        val box = Regex("bbox=([-0-9.,]+)").find(url)?.groupValues?.get(1)?.split(',')?.map { it.toDouble() / 20037508.342789244 }
        if ("GetMap" in url && "opengeo" in url && "bvel" !in url && box != null) {
            fun size(name: String) = Regex("[?&]$name=(\\d+)").find(url)!!.groupValues[1].toInt()
            val typed = "pcpn_typ" in url
            return made(url) { draw(size("width"), size("height"), box, time) { dbz, snow -> if (typed) (if (snow) 0xFFC8C8C8 else 0xFF0450A4).toInt() else if (dbz < 5) 0 else NOAA[((dbz + 30) * 2).toInt().coerceIn(NOAA.indices)] } }
        }
        Regex("REFP-F(\\d+)-0/(\\d+)/(\\d+)/(\\d+)\\.png").find(url)?.groupValues?.drop(1)?.map { it.toInt() }?.let { (minutes, z, x, y) ->
            val n = 1 shl z
            val tile = listOf(2.0 * x / n - 1, 1 - 2.0 * (y + 1) / n, 2.0 * (x + 1) / n - 1, 1 - 2.0 * y / n)
            val run = now() / 3600 * 3600 - 3600
            return made(url) { draw(256, 256, tile, run + minutes * 60) { dbz, snow -> if (dbz < 5) 0 else (if (snow) SNOW else RAIN).let { it[(dbz / 2.5).toInt().coerceIn(it.indices)] } } }
        }
        return fake.bytes(url, maxAge)
    }

    private fun made(url: String, make: () -> ByteArray) = synchronized(made) { made.getOrPut("${now()} $url", make) }

    /** [box] is west, south, east and north on the square map from -1 to 1. */
    private fun draw(w: Int, h: Int, box: List<Double>, time: Long, color: (Double, Boolean) -> Int): ByteArray {
        val pixels = IntArray(w * h)
        val hours = (time - now()) / 3600.0
        for (y in 0 until h step GRAIN) for (x in 0 until w step GRAIN) {
            val lon = (box[0] + (box[2] - box[0]) * x / w) * 180
            val lat = Math.toDegrees(2 * atan(exp((box[3] - (box[3] - box[1]) * y / h) * Math.PI)) - Math.PI / 2)
            val c = color(dbz(lon + 80, lat - 40.44, hours), lat > 41.4)
            for (dy in 0 until minOf(GRAIN, h - y)) for (dx in 0 until minOf(GRAIN, w - x)) pixels[(y + dy) * w + x + dx] = c
        }
        val b = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun dbz(x: Double, y: Double, hours: Double): Double {
        val behind = -0.1 + 0.25 * y + 0.14 * sin(2.3 * y) + 0.55 * hours - x
        val line = 66 * exp(-(behind / 0.13).pow(2)) * (0.45 + 0.75 * noise(x * 7 - hours * 4, y * 7))
        val trail = if (behind < 0) 0.0 else 44 * exp(-((behind - 0.6) / 0.55).pow(2)) * (0.25 + noise(x * 4 - hours * 2, y * 4 + 9))
        return maxOf(line, trail) - 6
    }

    private fun noise(x: Double, y: Double): Double {
        fun at(i: Int, j: Int) = ((i * 73856093 xor j * 19349663).let { it * (it * it * 15731 + 789221) + 1376312589 } and 0x7FFFFFFF) / 2147483647.0
        val i = floor(x).toInt()
        val j = floor(y).toInt()
        val u = (x - i).let { it * it * (3 - 2 * it) }
        val v = (y - j).let { it * it * (3 - 2 * it) }
        return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v
    }

    private companion object {
        /** Kept from test to test, since drawing takes the longest. */
        val made = mutableMapOf<String, ByteArray>()
        const val GRAIN = 3
        val DRY = Regex("(\"precipitation\":)\\[0.0(,0.0){15}]")
        fun colors(table: String) = table.chunked(6).map { (0xFF000000 or it.toLong(16)).toInt() }
        val NOAA = colors(Legends.NOAA_DBZ)
        val RAIN = colors(Legends.HRRR_RAIN)
        val SNOW = colors(Legends.HRRR_SNOW)
    }
}

/** Four models that part ways after a few days. */
private val MODELS: String = run {
    val names = listOf("ecmwf_ifs025", "gfs_seamless", "icon_seamless", "gem_seamless")
    val highs = listOf(14.0, 16.1, 1.2, 0.4, 3.0, 5.1, 7.7, 4.0, 2.2, 1.0)
    fun list(of: (Int) -> Double?) = (0..9).joinToString(",", "[", "]") { of(it)?.let { v -> "%.1f".format(java.util.Locale.US, v) } ?: "null" }
    val series = names.flatMapIndexed { m, n ->
        fun off(i: Int) = (m - 1.5) * (0.4 + 0.12 * i * i) * (if (i % 2 == 0) 1 else -1)
        val last = if (m == 2) 6 else 9
        listOf("\"temperature_2m_max_$n\":" + list { if (it > last) null else highs[it] + off(it) }, "\"temperature_2m_min_$n\":" + list { if (it > last) null else highs[it] - 7 + off(it) }, "\"precipitation_sum_$n\":" + list { if (it > last) null else maxOf(0.0, 4 * sin(it * 1.3) + m * 0.8) })
    }
    """{"daily":{"time":[${(0..9).joinToString(",") { "${1797915600L + it * 86400}" }}],${series.joinToString(",")}}}"""
}

/** A phone that is where the recordings were made. */
class StandInLocator(var at: LatLon? = LatLon(40.4406, -79.9959)) : Locator {
    override var allowed = true
    override var allowedInBackground = false
    var asked = 0
    override suspend fun find(): LatLon? { asked++; return at }
    override suspend fun name(at: LatLon): Pair<String, String>? = null
}

val home = Place("5206379", "Pittsburgh", "Pennsylvania", LatLon(40.44, -80.0), "US", "America/New_York")
val away = Place("5128581", "New York", "New York", LatLon(40.71, -74.0), "US", "America/New_York")
val far = Place("2988507", "Paris", "Île-de-France", LatLon(48.85, 2.35), "FR", "Europe/Paris")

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

/**
 * Waits for [condition] while the app's own coroutines run. They use the main thread and its clock, which in these
 * tests stand still unless they are moved.
 */
fun ComposeTestRule.until(seconds: Int = 15, condition: () -> Boolean) {
    val end = System.nanoTime() + seconds * 1_000_000_000L
    while (!condition()) {
        check(System.nanoTime() < end) { "Still not so after $seconds s" }
        // Letting the screen settle takes far longer than the app's own work, so that gets several turns in between.
        repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        mainClock.advanceTimeBy(160)
        waitForIdle()
    }
    waitForIdle()
}

/** Lets [millis] go by for the app's own coroutines and for what moves. */
fun ComposeTestRule.pass(millis: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    mainClock.advanceTimeBy(millis)
    waitForIdle()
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
