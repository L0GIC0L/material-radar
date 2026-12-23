package com.l0gic0l.materialradar.radar

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Camera
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.map.Drawing
import com.l0gic0l.materialradar.map.MapColors
import com.l0gic0l.materialradar.map.MapState
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A point on the map someone asked about. What is still being fetched is null. */
data class Tapped(val at: LatLon, val marks: List<Mark>, val near: Site?, val name: Place? = null, val forecast: Forecast? = null, val alerts: List<Alert>? = null, val loading: Boolean = true)

/** The radar page: the loop, what is drawn over it, the map they are on, and what was touched. */
@Stable
class RadarModel(
    private val web: Web,
    private val scope: CoroutineScope,
    internal val weather: Weather,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    /** All that comes from the settings and the look of the app. */
    data class Setup(val prefs: RadarPrefs, val units: Units, val zone: ZoneId, val tones: Tones, val colors: MapColors)

    val map = MapState(weather.state.value.run { camera ?: current?.let { Camera(it.at, NEAR) } ?: Camera(LatLon(38.5, -96.5), 3.3) })
    val engine = RadarEngine(web, scope, compute, clock = clock)
    val feed = OverlayFeed(web, scope, compute, clock)

    var tapped by mutableStateOf<Tapped?>(null)
        private set

    /** The station that is looked through, if it is a single one. */
    var site by mutableStateOf<Site?>(null)
        private set

    /** The storm of the past that is being looked back at, if it is one with a name. */
    var storm by mutableStateOf<GreatStorm?>(null)
        private set

    private var setup: Setup? = null
    private var asking: Job? = null

    init {
        map.onRest = { v ->
            engine.look(v)
            feed.look(v)
            weather.update { copy(camera = map.camera) }
        }
        map.onScreen = { engine.screen = it }
        map.onTap = ::tap
        map.onHold = ::tap
        scope.launch {
            feed.state.map { it.marks }.distinctUntilChanged().collectLatest { marks ->
                val (drawing, night) = withContext(compute) { draw(marks) to Marks.geoJson(marks[Overlay.NIGHT].orEmpty()) }
                map.marks = drawing
                map.night = night
            }
        }
        // Whoever turns to another place wants to see that one on the map as well, unless it was just touched there.
        val first = weather.state.value.current?.id
        scope.launch { weather.state.map { it.current?.id }.distinctUntilChanged().dropWhile { it == first }.collect { id -> if (id != tapped?.name?.id) weather.state.value.current?.let(::go) } }
        scope.launch { weather.state.map { Triple(it.here, it.places, it.current) }.distinctUntilChanged().collectLatest { pin(); setup?.let(::overlays) } }
        // Looking back, the warnings are those of the time on the timeline, in steps of a quarter of an hour.
        scope.launch {
            engine.state.map { s -> (s.mode as? Mode.Past)?.let { m -> (s.slot?.time?.takeIf { it in m.from.epochSecond - 900..m.from.epochSecond + 4 * 3600 } ?: m.from.epochSecond).let { t -> Instant.ofEpochSecond(t / 900 * 900) } } }.distinctUntilChanged().collectLatest { feed.show(it) }
        }
    }

    fun setup(new: Setup) {
        val old = setup
        if (new == old) return
        setup = new
        if (old == null || old.prefs.map != new.prefs.map || old.colors != new.colors) map.style = BaseMap.json(new.prefs.map, new.colors)
        map.opacity = new.prefs.opacity / 100f
        map.smooth = new.prefs.smooth
        map.turns = new.prefs.rotate
        map.alerts = Overlay.ALERTS in new.prefs.overlays
        engine.configure(new.prefs, new.tones)
        overlays(new)
    }

    private fun overlays(s: Setup) = feed.configure(s.prefs.overlays - setOf(Overlay.ALERTS, Overlay.LIGHTNING), s.units, s.zone, weather.state.value.current?.let { it.name to it.at })

    /** Whether the page can be seen. */
    fun show(visible: Boolean) {
        engine.active(visible)
        feed.active(visible)
    }

    fun go(place: Place) {
        dismiss()
        map.go(place.at, maxOf(map.eye.zoom, NEAR))
    }

    fun live() { site = null; storm = null; engine.show(Mode.Live) }

    fun look(through: Site, velocity: Boolean = false) {
        dismiss()
        site = through
        storm = null
        engine.show(Mode.Site(through.id, velocity))
        if (map.eye.center.distanceTo(through.at) > 250_000 || map.eye.zoom < 6) map.go(through.at, maxOf(map.eye.zoom, NEAR))
    }

    fun velocity(on: Boolean) { site?.let { engine.show(Mode.Site(it.id, on)) } }

    /** Shows the two hours after [from]. */
    fun replay(from: Instant) {
        dismiss()
        site = null
        storm = null
        engine.show(Mode.Past(from))
    }

    fun replay(storm: GreatStorm) {
        replay(storm.from)
        this.storm = storm
        map.go(storm.at, storm.zoom)
    }

    private fun tap(at: LatLon) {
        val reach = REACH * map.eye.metersPerDp
        val marks = feed.state.value.marks
        val near = Marks.at(marks[Overlay.SITES].orEmpty(), at, reach).firstOrNull()?.let { Sites.of(it.label) }
        if (near != null) return look(near)
        val found = Marks.at((marks - setOf(Overlay.SITES, Overlay.NIGHT)).values.flatten(), at, reach).distinctBy { it.title to it.text }
        val first = Tapped(at, found, Sites.near(at))
        tapped = first
        pin()
        asking?.cancel()
        // The answers come after the finger is up, each as soon as it is there.
        asking = scope.launch {
            coroutineScope {
                launch { orNull { weather.nameOf(at) }?.let { name -> tell(at) { copy(name = name) } } }
                launch { orNull { weather.lookUp(at) }?.let { f -> tell(at) { copy(forecast = f) } } }
                if (Nws.covers(at)) launch { orNull { Nws.parseAlerts(web.text(Nws.alertsUrl(at), 120)) }?.let { a -> tell(at) { copy(alerts = a.sortedWith(Alert.WORST_FIRST)) } } }
            }
            tell(at) { copy(loading = false) }
        }
    }

    private fun tell(at: LatLon, change: Tapped.() -> Tapped) { tapped = tapped?.let { if (it.at == at) it.change() else it } }

    fun dismiss() {
        asking?.cancel()
        tapped = null
        pin()
    }

    /** The bulletin behind a mark. */
    suspend fun read(url: String): String? = orNull { Nws.reflow(web.text(url, 3600).lines().dropWhile { it.isBlank() || it.length < 5 }.joinToString("\n")) }

    private fun pin() {
        val state = weather.state.value
        map.pins = buildJsonObject {
            put("type", "FeatureCollection")
            putJsonArray("features") {
                fun point(at: LatLon, kind: String, label: String) = addJsonObject {
                    put("type", "Feature")
                    putJsonObject("geometry") { put("type", "Point"); putJsonArray("coordinates") { add(at.lon); add(at.lat) } }
                    putJsonObject("properties") { put("kind", kind); put("label", label) }
                }
                for (p in state.places) point(p.at, "place", p.name)
                state.here?.let { point(it.at, "here", "") }
                tapped?.let { point(it.at, "tap", "") }
            }
        }.toString()
    }

    companion object {
        /** The zoom at which a place is looked at. */
        const val NEAR = 7.0

        /** Dp around a finger that count as touched. */
        private const val REACH = 20

        /** From the lowest to the topmost. */
        private val ORDER = listOf(Overlay.OUTLOOK, Overlay.AVIATION, Overlay.TROPICAL, Overlay.FRONTS, Overlay.WARNINGS, Overlay.SITES, Overlay.STATIONS, Overlay.FIRES, Overlay.QUAKES, Overlay.REPORTS, Overlay.CELLS)

        internal fun draw(marks: Map<Overlay, List<Mark>>): Drawing {
            val all = ORDER.flatMapIndexed { level, o -> marks[o].orEmpty().map { it.copy(rank = it.rank + level * 10_000) } }
            return Drawing(Marks.geoJson(all), all.mapNotNullTo(mutableSetOf()) { m -> m.icon?.takeIf { it != Sign.WORDS }?.let { it to m.color } })
        }
    }
}
