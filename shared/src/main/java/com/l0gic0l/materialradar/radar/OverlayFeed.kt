package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Web
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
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

    /** What an overlay was loaded for: if any of it changes, it is loaded again. */
    private data class For(val units: Units, val zone: ZoneId, val home: Pair<String, LatLon>?, val past: Instant?, val area: MapWindow?)
    private class Loading(val what: For, val job: Job)

    private var overlays = emptySet<Overlay>()
    private var units = Units.forLocale(Locale.US, false)
    private var zone: ZoneId = ZoneId.of("UTC")
    private var home: Pair<String, LatLon>? = null
    private var past: Instant? = null
    private var view: Viewport? = null
    private var ticker: Job? = null

    private val areas = mutableMapOf<Overlay, MapWindow>()
    private val done = mutableMapOf<Overlay, Pair<For, Long>>()
    private val running = mutableMapOf<Overlay, Loading>()

    /** Seconds until those that failed are asked for again. */
    private val waits = mutableMapOf<Overlay, Long>()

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

    /** The time looked back at, or null for now. */
    fun show(past: Instant?) { if (past != this.past) { this.past = past; refresh() } }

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
            if (last?.first == what && (past != null || clock() - last.second < Overlays.period(o)) || running[o]?.what == what) continue
            running[o]?.job?.cancel()
            running[o] = Loading(what, scope.launch { load(o, what, view) })
        }
    }

    private suspend fun load(o: Overlay, what: For, view: Viewport) {
        val now = Instant.ofEpochSecond(clock())
        val ok = try {
            if (o == Overlay.WIND) {
                val wind = if (what.past != null) null else withContext(compute) { WindField.parse(WindField.urls(view, now.truncatedTo(ChronoUnit.HOURS)).map { web.text(it, Overlays.period(o).toInt()) }) }
                _state.update { it.copy(wind = wind) }
            } else {
                val marks = withContext(compute) { Overlays.load(web, o, view, Wording(what.units, what.zone, now), what.past, what.home) }
                _state.update { it.copy(marks = it.marks + (o to marks)) }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        _state.update { it.copy(failed = if (ok) it.failed - o else it.failed + o) }
        // A lost connection is often back at once; a service that is down gets more and more time.
        val wait = if (ok) null else minOf(waits[o]?.let { it * 2 } ?: AGAIN, MOST)
        if (wait == null) waits -= o else waits[o] = wait
        done[o] = what to clock() - if (wait == null) 0 else Overlays.period(o) - wait
        running -= o
    }

    private companion object {
        /** Milliseconds between two looks at what is due. */
        const val TICK = 15_000L

        /** Seconds after the first failure, and in the end. */
        const val AGAIN = 10L
        const val MOST = 60L
    }
}
