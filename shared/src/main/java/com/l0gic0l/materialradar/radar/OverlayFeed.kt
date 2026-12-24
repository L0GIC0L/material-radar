package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Web
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OverlayState(
    val marks: Map<Overlay, List<Mark>> = emptyMap(),
    val wind: WindField? = null,
    /** Those that did not load the last time; what they had before stays. */
    val failed: Set<Overlay> = emptySet(),
)

/** Loads the overlays that are turned on and keeps them fresh, each at its own pace, while the map is looked at. */
class OverlayFeed(
    private val web: Web,
    private val scope: CoroutineScope,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val _state = MutableStateFlow(OverlayState())
    val state: StateFlow<OverlayState> = _state.asStateFlow()

    /** What an overlay was loaded for: if any of it changes, it is loaded again. [past] is the beginning of the hours looked back at. */
    private data class For(val units: Units, val zone: ZoneId, val home: Pair<String, LatLon>?, val past: Instant?, val area: MapWindow?)
    private class Loading(val what: For, val job: Job)

    /** What an overlay was loaded for, when it is due again, and how many seconds that takes if something was missing. */
    private class Done(val what: For, val due: Long, val wait: Long)

    private var overlays = emptySet<Overlay>()
    private var units = Units.forLocale(Locale.US, false)
    private var zone: ZoneId = ZoneId.of("UTC")
    private var home: Pair<String, LatLon>? = null
    private var past: Instant? = null
    private var moment: Instant? = null
    private var view: Viewport? = null
    private var ticker: Job? = null

    private val areas = mutableMapOf<Overlay, MapWindow>()
    private val done = mutableMapOf<Overlay, Done>()
    private val running = mutableMapOf<Overlay, Loading>()

    /** What came with things that only go along with an overlay, see [Overlays.load]. */
    private val said = ConcurrentHashMap<String, Pair<Instant, String>>()

    /** The warnings of the past, by the quarter of an hour from which they are shown. */
    private val quarters = TreeMap<Instant, List<Mark>>()

    fun configure(overlays: Set<Overlay>, units: Units, zone: ZoneId, home: Pair<String, LatLon>?) {
        this.overlays = overlays
        this.units = units
        this.zone = zone
        this.home = home
        for (gone in (done.keys + running.keys) - overlays) {
            running.remove(gone)?.job?.cancel()
            done -= gone
        }
        _state.update { s -> OverlayState(s.marks.filterKeys { it in overlays }, s.wind.takeIf { Overlay.WIND in overlays }, s.failed intersect overlays) }
        refresh()
    }

    fun look(view: Viewport) { this.view = view; refresh() }

    /** Looks back at the hours from [past] on, of which [moment] is on the map; null for now. */
    fun show(past: Instant?, moment: Instant? = past) {
        if (past != this.past) {
            this.past = past
            quarters.clear()
            // What was in force at another time has no place on this map.
            _state.value = OverlayState()
        }
        this.moment = moment
        turn()
        refresh()
    }

    /** Puts the warnings of the moment looked back at on the map. */
    private fun turn() {
        if (Overlay.WARNINGS !in overlays) return
        val marks = moment?.let { quarters.floorEntry(it) ?: quarters.firstEntry() }?.value ?: return
        if (_state.value.marks[Overlay.WARNINGS] !== marks) _state.update { it.copy(marks = it.marks + (Overlay.WARNINGS to marks)) }
    }

    fun active(value: Boolean) {
        if (value == (ticker != null)) return
        ticker?.cancel()
        ticker = if (value) scope.launch { while (true) { refresh(); delay(TICK) } } else null
        if (!value) { running.values.forEach { it.job.cancel() }; running.clear() }
    }

    private fun refresh() {
        val view = view ?: return
        if (ticker == null) return
        for (o in overlays) {
            val area = if (Overlays.local(o)) areas[o]?.takeIf { it.covers(view) && it.zoom == MapWindow.around(view, 0..22, 256).zoom } ?: MapWindow.around(view, 0..22, 256).also { areas[o] = it } else null
            val what = For(units, zone, home.takeIf { o == Overlay.CELLS }, past, area)
            val last = done[o]
            if (last?.what == what && clock() < last.due || running[o]?.what == what) continue
            running[o]?.job?.cancel()
            running[o] = Loading(what, scope.launch { load(o, what, view) })
        }
    }

    private suspend fun load(o: Overlay, what: For, view: Viewport) {
        val now = Instant.ofEpochSecond(clock())
        var whole = true
        suspend fun marks(past: Instant?): List<Mark> {
            val loaded = withContext(compute) { Overlays.load(web, o, view, Wording(what.units, what.zone, now), past, what.home, said) }
            whole = whole && loaded.whole
            return loaded.marks
        }
        val came = try {
            if (o == Overlay.WIND) {
                val wind = if (what.past != null) null else withContext(compute) { WindField.parse(WindField.urls(view, now.truncatedTo(ChronoUnit.HOURS)).map { web.text(it, Overlays.period(o).toInt()) }) }
                _state.update { it.copy(wind = wind) }
            } else if (o == Overlay.WARNINGS && what.past != null) {
                // The loop goes through a quarter of an hour in less time than its warnings may take to come. So they are all fetched ahead.
                val from = what.past.epochSecond
                for (t in from / 900 * 900..from + Mode.Past.MINUTES * 60 step 900) {
                    val quarter = Instant.ofEpochSecond(t)
                    quarters[quarter] = marks(quarter)
                    turn()
                }
            } else {
                val marks = marks(what.past)
                _state.update { it.copy(marks = it.marks + (o to marks)) }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        _state.update { it.copy(failed = if (came) it.failed - o else it.failed + o) }
        // A lost connection is often back at once; a service that is down gets more and more time. The past does not change.
        val wait = if (came && whole) 0 else ((done[o]?.wait ?: 0) * 2).coerceIn(AGAIN, MOST)
        done[o] = Done(what, if (wait > 0) clock() + wait else if (what.past != null) Long.MAX_VALUE else clock() + Overlays.period(o), wait)
        running -= o
    }

    private companion object {
        /** Milliseconds between two looks at what is due. */
        const val TICK = 5_000L

        /** Seconds after the first failure, and in the end. */
        const val AGAIN = 10L
        const val MOST = 60L
    }
}
