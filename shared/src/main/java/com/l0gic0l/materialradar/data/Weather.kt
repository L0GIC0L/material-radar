package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.LatLon
import java.io.IOException
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** Why the last update did not work. */
enum class Problem(val label: String) {
    OFFLINE("No connection"), BUSY("The service is busy, please try again later"), FAILED("The service did not answer as expected");

    companion object {
        fun of(e: Exception): Problem = when { e is WebError && (e.code == 429 || e.code == 503) -> BUSY; e is WebError -> FAILED; e is IOException -> OFFLINE; else -> FAILED }
    }
}

data class Status(val loading: Boolean = false, val problem: Problem? = null)

/**
 * The places, the settings and the weather, for the screens, the widgets and the background updates
 * alike. There is one per process.
 */
class Weather(
    private val web: Web,
    private val store: Store,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Instant = Instant::now,
) {
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _reports = MutableStateFlow(store.reports(_state.value.pages.map { it.id }))
    val reports: StateFlow<Map<String, Report>> = _reports.asStateFlow()

    private val _status = MutableStateFlow(emptyMap<String, Status>())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    private val locks = mutableMapOf<String, Mutex>()

    /** How often each place has been asked about in vain. */
    private val misses = ConcurrentHashMap<String, Int>()
    private val saving = Mutex()

    init {
        // Dragging a slider makes many states a second; the last one is enough.
        scope.launch { _state.drop(1).collectLatest { delay(300); flush() } }
    }

    /** Writes the settings now, for when there may be no later. */
    suspend fun flush() = saving.withLock { withContext(io) { store.save(_state.value) } }

    fun update(change: AppState.() -> AppState) = _state.update(change)
    fun setPrefs(change: UiPrefs.() -> UiPrefs) = update { copy(prefs = prefs.change()) }
    fun select(id: String) = update { copy(selected = id) }

    /** Saves [place], unless it is there already, and shows it. */
    fun addPlace(place: Place) = update { copy(places = if (pages.any { it.id == place.id }) places else places + place, selected = place.id) }

    /** Undoes [removePlace]: the place goes back to where it was in the list, and is the [chosen] one again if it was. */
    fun putBack(place: Place, at: Int, chosen: Boolean) = update {
        if (places.any { it.id == place.id }) this else copy(places = places.toMutableList().apply { add(at.coerceIn(0, size), place) }, selected = if (chosen) place.id else selected)
    }

    fun removePlace(id: String) {
        update {
            val index = pages.indexOfFirst { it.id == id }
            val left = pages.filter { it.id != id }
            copy(places = places.filter { it.id != id }, selected = if (selected == id) left.getOrNull(index.coerceIn(0, (left.size - 1).coerceAtLeast(0)))?.id else selected)
        }
        forget(id)
    }

    /** Puts the places in the order of [ids]. One that is not among them goes to the end. */
    fun orderPlaces(ids: List<String>) = update { copy(places = places.sortedBy { p -> ids.indexOf(p.id).let { if (it < 0) ids.size else it } }) }
    fun renamePlace(id: String, name: String) = update { copy(places = places.map { if (it.id == id) it.copy(name = name) else it }) }

    /** The phone moved. The forecast is kept as long as it is still about the same area. */
    fun setHere(place: Place) {
        val old = _reports.value[Place.HERE]
        if (old != null && old.at.distanceTo(place.at) > SAME_AREA) forget(Place.HERE)
        update { copy(here = place, selected = selected ?: Place.HERE) }
    }

    /** The phone may have been carried elsewhere: if it is followed, its place moves along. */
    suspend fun follow(locator: Locator) {
        val here = _state.value.here ?: return
        val at = locator.find() ?: return
        if (at.distanceTo(here.at) <= SAME_AREA) return
        val place = nameOf(at, locator::name).copy(id = Place.HERE)
        // Someone may have taken it off the list in the meantime.
        if (_state.value.here != null) setHere(place)
    }

    fun forgetHere() {
        update { copy(here = null, selected = if (selected == Place.HERE) places.firstOrNull()?.id else selected) }
        forget(Place.HERE)
    }

    private fun forget(id: String) {
        _reports.update { it - id }
        _status.update { it - id }
        store.delete(id)
    }

    /**
     * Brings the weather of [place] up to date, as far as it is old enough to have changed. What cannot be
     * fetched stays as it was. With [force] only the last minute counts as new; the forecast may be [every]
     * seconds old, at least.
     */
    suspend fun refresh(place: Place, force: Boolean = false, every: Int = FORECAST_AGE) {
        val before = misses[place.id]
        lock(place.id).withLock {
            // While this one waited for its turn, another has had no for an answer.
            if (misses[place.id] != before) return
            val old = _reports.value[place.id]?.takeIf { it.at.distanceTo(place.at) <= SAME_AREA }
            val saved = _state.value.pages.any { it.id == place.id }
            val t = clock().epochSecond
            fun due(at: Long?, age: Int) = at == null || at > t + 60 || t - at >= if (force) minOf(age, FORCED) else age
            val model = _state.value.prefs.model
            val wantForecast = old?.model != model || due(old.forecast?.fetchedAt, maxOf(every, FORECAST_AGE))
            val wantAir = due(old?.airAt, AIR_AGE)
            val wantAlerts = Nws.covers(place.at) && due(old?.alertsAt, ALERTS_AGE)
            if (!wantForecast && !wantAir && !wantAlerts) return
            _status.update { it + (place.id to Status(loading = true, it[place.id]?.problem)) }
            var problem: Problem? = null
            try {
                val report = coroutineScope {
                    val forecast = async { if (wantForecast) attempt({ problem = it }) { OpenMeteo.parseForecast(web.text(OpenMeteo.forecastUrl(place.at, model)), clock()) } else old?.forecast }
                    val air = async { if (wantAir) attempt { OpenMeteo.parseAir(web.text(OpenMeteo.airUrl(place.at))) } else null }
                    val alerts = async { if (wantAlerts) attempt { Nws.parseAlerts(web.text(Nws.alertsUrl(place.at))) } else null }
                    val newAir = air.await()
                    val newAlerts = alerts.await()
                    Report(
                        at = place.at, forecast = forecast.await() ?: old?.forecast, model = if (problem == null) model else old?.model ?: model, air = newAir ?: old?.air, airAt = if (newAir != null) t else old?.airAt ?: 0,
                        alerts = (newAlerts ?: old?.alerts.orEmpty()).filter { it.activeAt(clock()) }.sortedWith(Alert.WORST_FIRST), alertsAt = if (newAlerts != null) t else old?.alertsAt ?: 0,
                    )
                }
                // The place may have been removed, or the phone may have moved on, in the meantime.
                val still = _state.value.pages.firstOrNull { it.id == place.id }
                if (if (still != null) still.at.distanceTo(place.at) <= SAME_AREA else !saved) {
                    _reports.update { it + (place.id to report) }
                    withContext(io) { runCatching { store.save(place.id, report) } }
                }
            } finally {
                if (problem != null) misses.merge(place.id, 1, Int::plus)
                _status.update { it + (place.id to Status(problem = problem)) }
            }
        }
    }

    suspend fun refreshAll(force: Boolean = false, every: Int = FORECAST_AGE) = coroutineScope { _state.value.pages.map { async { refresh(it, force, every) } }.awaitAll() }

    /** A forecast for anywhere, without keeping it. */
    suspend fun lookUp(at: LatLon): Forecast = OpenMeteo.parseForecast(web.text(OpenMeteo.forecastUrl(at, _state.value.prefs.model), maxAge = FORECAST_AGE), clock())

    /** The place a point belongs to, as far as anyone can tell: by the nearest city in the US, else by what [ask] says, else by its coordinates. */
    suspend fun nameOf(at: LatLon, ask: suspend (LatLon) -> Pair<String, String>? = { null }): Place {
        val known = (if (Nws.covers(at)) attempt { Nws.parsePointName(web.text(Nws.pointUrl(at), maxAge = 7 * 86400)) } else null) ?: ask(at)
        val id = at.coarse().let { "${it.lat},${it.lon}" }
        return known?.let { (city, state) -> Place(id, city, state, at) } ?: Place(id, at.label(), "", at)
    }

    suspend fun models(place: Place): ModelRuns = OpenMeteo.parseModels(web.text(OpenMeteo.modelsUrl(place.at), maxAge = AIR_AGE))

    /** The places of that name or ZIP code, or the one at those coordinates. */
    suspend fun search(name: String): List<Place> {
        if (name.isBlank()) return emptyList()
        LatLon.parse(name)?.let { return listOf(nameOf(it)) }
        return OpenMeteo.parsePlaces(web.text(OpenMeteo.searchUrl(name, Locale.getDefault().language), maxAge = 86400))
    }

    /** The settings and places as text, to keep or to take to another phone. */
    fun backup(): String = StateJson.encodeToString(Backup.serializer(), Backup(state = _state.value.copy(here = null, camera = null, widgets = emptyMap())))

    /** Whether [text] was a backup. Following the phone's place is up to this phone, and so are its widgets. */
    fun restore(text: String): Boolean {
        val backup = runCatching { StateJson.decodeFromString(Backup.serializer(), text) }.getOrNull()?.takeIf { it.app == Backup.APP } ?: return false
        _state.update { old -> backup.state.copy(here = old.here, camera = old.camera, widgets = old.widgets).let { it.copy(selected = it.current?.id) } }
        return true
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Serializable
    private data class Backup(@EncodeDefault(EncodeDefault.Mode.ALWAYS) val app: String = "", val state: AppState) {
        constructor(state: AppState) : this(APP, state)

        companion object { const val APP = "material-radar" }
    }

    private fun lock(id: String) = synchronized(locks) { locks.getOrPut(id) { Mutex() } }

    /** Null when it did not work, after telling [on] why. */
    private suspend fun <T> attempt(on: (Problem) -> Unit = {}, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        on(Problem.of(e))
        null
    }

    companion object {
        /** Seconds until each is worth asking for again. */
        private const val FORECAST_AGE = 10 * 60
        private const val ALERTS_AGE = 3 * 60
        private const val AIR_AGE = 60 * 60
        private const val FORCED = 60

        /** Meters over which the weather is taken to be the same. */
        private const val SAME_AREA = 3000.0
    }
}
