package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.io.IOException
import java.time.Instant
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The pictures on the map, from the bottom to the top. */
enum class Layer { SATELLITE, RADAR, LIGHTNING }

/** The map. A [picture][show] is painted over afterwards, so it has to be copied before the call returns. */
interface Screen {
    fun show(layer: Layer, picture: Bitmap?, window: MapWindow?)
}

/** What is looked at: all radars now, a single one, or how it was. */
sealed interface Mode {
    data object Live : Mode
    data class Site(val id: String, val velocity: Boolean) : Mode
    data class Past(val from: Instant) : Mode
}

/** A painted picture of the loop that belongs to whoever asked for it. */
class Still(val time: Long, val picture: Bitmap, val window: MapWindow, val credit: String)

/** What the radar says about a point: how much of what, in the unit of [scale]. */
data class Reading(val kind: Kind?, val value: Double, val scale: Scale)

data class LoopState(
    val slots: List<Slot> = emptyList(),
    /** The slots whose picture is there for what the map shows. */
    val loaded: Set<Int> = emptySet(),
    /** Those that have something to show in the middle of the map: their own picture, or one that stands in for it. */
    val seen: Set<Int> = emptySet(),
    val index: Int = 0,
    /** The last slot that was measured; what follows is a forecast. */
    val newest: Int = -1,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val problem: Problem? = null,
    val name: String = "",
    val credits: List<String> = emptyList(),
    val scale: Scale = Scale.TYPED,
    val mode: Mode = Mode.Live,
    /** Goes up whenever there may be something else to read from the pictures: one came or failed, they show another part of the world, or have other colors. */
    val edition: Int = 0,
) {
    val slot: Slot? get() = slots.getOrNull(index)
}

/**
 * Loads the pictures of the loop for what the map shows, plays them, and paints them in the chosen colors.
 * Everything but the painting and the network happens on the thread of [scope].
 */
class RadarEngine(
    private val web: Web,
    private val scope: CoroutineScope,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    /** Pictures per second, instead of what the settings say. */
    private val pace: Float? = null,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val _state = MutableStateFlow(LoopState())
    val state: StateFlow<LoopState> = _state.asStateFlow()

    /** The map to paint on; a new one gets everything the last one had. */
    var screen: Screen? = null
        set(value) { field = value; shown.clear(); paints.trySend(Unit) }

    private data class Wanted(val source: RadarSource, val moment: Moment)

    /** Pictures that go with the loop: for each slot the nearest one, if it is within [most] seconds. */
    private class Track(val source: RadarSource, val moments: List<Moment>, val most: Long)

    /** [measured] is what there is, [best] what there would be if every service were up. */
    private class Plan(val slots: List<Slot>, val best: RadarSource?, val measured: RadarSource, val ahead: RadarSource?, val extras: Map<Layer, Track>) {
        val sources = (listOfNotNull(measured, ahead) + extras.values.map { it.source }).distinct()

        fun of(layer: Layer, slot: Slot): Wanted? =
            if (layer == Layer.RADAR) Wanted(if (slot.ahead) ahead!! else measured, slot.moment)
            else extras[layer]?.let { t -> Loop.nearest(t.moments, slot.time, t.most)?.let { Wanted(t.source, it) } }

        /** In the order they are of use: the newest first, back in time, then the forecast, then what is only background. */
        val order: List<Wanted> = run {
            val turns = slots.filter { !it.ahead }.reversed() + slots.filter { it.ahead }
            (turns.mapNotNull { of(Layer.RADAR, it) } + turns.flatMap { s -> extras.keys.mapNotNull { of(it, s) } }).distinct()
        }
    }

    /** What is on the map now, to paint only what changed. */
    private data class Look(val frame: Frame?, val lut: IntArray?, val smooth: Boolean, val window: MapWindow?) {
        override fun equals(other: Any?) = other is Look && other.frame === frame && other.lut === lut && other.smooth == smooth && other.window == window
        override fun hashCode() = System.identityHashCode(frame)
    }

    private class Canvas {
        private var colors = IntArray(0)
        private var picture: Bitmap? = null

        fun paint(frame: Frame, lut: IntArray, smooth: Boolean, window: MapWindow = frame.window): Bitmap {
            val w = window.width
            val h = window.height
            if (colors.size != w * h) colors = IntArray(w * h)
            Painter.paint(frame, lut, smooth, colors, window)
            val b = picture?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { picture = it }
            b.setPixels(colors, 0, w, 0, 0, w, h)
            return b
        }
    }

    private var view: Viewport? = null
    private var prefs = RadarPrefs()
    private var tones = Tones(0, 0, 0, dark = true)
    private var plan: Plan? = null
    private var active = false

    /** Whether to start playing as soon as there is something to play. */
    private var startsPlaying = true

    private val windows = mutableMapOf<RadarSource, MapWindow>()
    private val frames = mutableMapOf<Wanted, Frame>()

    /** The pictures that could not be had when they were last asked for. */
    private val missing = mutableSetOf<Wanted>()
    private val luts = mutableMapOf<Scale, IntArray>()
    private val canvases = mutableMapOf<Layer, Canvas>()
    private val shown = mutableMapOf<Layer, Look>()
    private val paints = Channel<Unit>(Channel.CONFLATED)
    private var loader: Job? = null
    private var player: Job? = null
    private var lastFailure: Exception? = null

    init { scope.launch { for (x in paints) paint() } }

    /** The map came to rest at [view]. */
    fun look(view: Viewport) {
        this.view = view
        val plan = plan
        val same = plan != null && _state.value.problem == null && plan.sources.all { s -> windows[s].let { it != null && MapWindow.next(it, view, s.levels, s.grid) === it } } &&
            (_state.value.mode != Mode.Live || plan.best == choice(view).first())
        if (!same) restart(DEBOUNCE)
        // Of what is coarser than the map only the part in view is painted.
        paints.trySend(Unit)
    }

    /** The radars for what the map shows, the best one first. */
    private fun choice(view: Viewport) = RadarSource.measured(view.center, view.zoom, prefs.product, prefs.sharp, (plan?.best as? Closeup)?.site)

    fun configure(prefs: RadarPrefs, tones: Tones) {
        val old = this.prefs
        val repaint = tones != this.tones || prefs.colors != old.colors || prefs.hideWeak != old.hideWeak
        this.prefs = prefs
        this.tones = tones
        if (repaint) { luts.clear(); readAgain() }
        if (plan == null) startsPlaying = prefs.autoPlay else if (prefs.autoPlay != old.autoPlay) if (prefs.autoPlay) play() else pause()
        fun part(p: RadarPrefs) = listOf(p.product, p.sharp, p.length, p.step, p.ahead, p.satellite, Overlay.LIGHTNING in p.overlays)
        if (part(old) != part(prefs)) restart(0) else paints.trySend(Unit)
    }

    fun show(mode: Mode) {
        if (mode == _state.value.mode) return
        val switching = (mode as? Mode.Site)?.id != null && (mode as Mode.Site).id == (_state.value.mode as? Mode.Site)?.id
        _state.update { it.copy(mode = mode, problem = null) }
        if (!switching) startsPlaying = prefs.autoPlay
        restart(0)
    }

    /** Whether anyone is looking. Without that nothing is loaded and nothing moves. */
    fun active(value: Boolean) {
        if (active == value) return
        active = value
        if (value) restart(0) else loader?.cancel()
        run()
    }

    fun play() {
        startsPlaying = false
        if (_state.value.slots.size < 2) return
        _state.update { it.copy(playing = true) }
        run()
    }

    fun pause() {
        startsPlaying = false
        _state.update { it.copy(playing = false) }
        player?.cancel()
    }

    fun seek(index: Int) {
        pause()
        _state.update { it.copy(index = index.coerceIn(0, (it.slots.size - 1).coerceAtLeast(0))) }
        paints.trySend(Unit)
    }

    fun step(by: Int) = seek(_state.value.index + by)

    /** Whether the picture on the map shows a point. Only then it is dry where there is nothing to [read]. */
    fun covers(at: LatLon): Boolean = under(at) != null

    /** The picture on the map, and where in it a point is. */
    private fun under(at: LatLon): Pair<Frame, Int>? {
        val slot = _state.value.slot ?: return null
        val frame = plan?.let { frame(it, Layer.RADAR, slot) } ?: return null
        return frame.window.index(at).takeIf { it >= 0 }?.let { frame to it }
    }

    /** What the picture on the map says about a point, or null where it says nothing. */
    fun read(at: LatLon): Reading? {
        val (frame, i) = under(at) ?: return null
        val raw = frame.data[i].toInt() and 0xFF
        if (raw == 0) return null
        return when (frame.scale) {
            Scale.TYPED -> Reading(Scales.kindAt(raw), Scales.typedDbzAt(raw), frame.scale)
            Scale.DBZ -> Reading(null, Scales.dbzAt(raw), frame.scale)
            Scale.KNOTS -> Reading(null, Scales.knotsAt(raw), frame.scale)
            Scale.KFT -> Reading(null, Scales.topAt(raw), frame.scale)
            else -> null
        }
    }

    /** The color of a place in every slot, 0 where there is nothing: when the rain comes and when it goes. */
    fun along(at: LatLon): List<Int> {
        val plan = plan ?: return emptyList()
        return plan.slots.map { slot ->
            val frame = frame(plan, Layer.RADAR, slot) ?: return@map 0
            val i = frame.window.index(at)
            if (i < 0) 0 else lut(frame.scale)[frame.data[i].toInt() and 0xFF].let { if (it ushr 24 == 0) 0 else it }
        }
    }

    /** The loop as pictures of their own for somewhere without a map, such as a widget: what could be loaded, from the oldest to the newest. */
    suspend fun stills(view: Viewport, newest: Boolean = false): List<Still> = coroutineScope {
        val plan = plan(view)
        val source = plan.measured
        val window = MapWindow.around(view, source.levels, source.grid)
        val colors = lut(source.scale)
        val gate = Semaphore(PARALLEL)
        plan.slots.filter { !it.ahead }.let { if (newest) it.takeLast(1) else it }.map { slot ->
            async {
                val frame = gate.withPermit { picture(Wanted(source, slot.moment), window) } ?: return@async null
                Still(slot.time, withContext(compute) { Canvas().paint(frame, colors, prefs.smooth) }, window, source.credit)
            }
        }.awaitAll().filterNotNull()
    }

    /** Lets go of the pictures while the app is out of sight; they come back from the cache on disk. */
    fun forget() {
        if (active) return
        frames.clear()
        canvases.clear()
        readAgain()
    }

    /** Finds out what there is to see now, and lets everyone know who has read from it. */
    private fun readAgain(change: (LoopState) -> LoopState = { it }) = _state.update { s ->
        fun those(test: Plan.(Slot) -> Boolean): Set<Int> = plan?.run { slots.indices.filterTo(mutableSetOf()) { test(slots[it]) } }.orEmpty()
        change(s).copy(
            loaded = those { slot -> of(Layer.RADAR, slot)!!.let { w -> frames[w]?.window.let { it != null && it == windows[w.source] } } },
            seen = those { slot -> frame(this, Layer.RADAR, slot).let { it != null && it.window.index(view!!.center) >= 0 } },
            edition = s.edition + 1,
        )
    }

    private fun restart(wait: Long) {
        loader?.cancel()
        if (!active || view == null) return
        loader = scope.launch {
            delay(wait)
            var again = AGAIN
            while (true) {
                load()
                // A lost connection is often back at once; a service that is down gets more and more time.
                if (_state.value.problem == null) again = AGAIN
                delay(if (_state.value.problem == null) NEWS else again)
                again = minOf(again * 2, NEWS)
            }
        }
    }

    private suspend fun load() {
        val view = view ?: return
        _state.update { it.copy(loading = true) }
        lastFailure = null
        val problem = try {
            val plan = plan(view)
            settle(plan, view)
            fetch(plan)
            // Whatever has stood in is no longer needed.
            frames.keys.retainAll(plan.order.toSet())
            if (_state.value.let { s -> s.loaded.any { it <= s.newest } }) null else lastFailure?.let(Problem::of)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Problem.of(e)
        }
        readAgain { it.copy(loading = false, problem = problem) }
    }

    /** Asks everyone involved what they have, and lines it up. */
    private suspend fun plan(view: Viewport): Plan = coroutineScope {
        val mode = _state.value.mode
        val choice = if (mode == Mode.Live) choice(view) else emptyList()
        val extras = async { if (mode is Mode.Past) emptyMap() else extras(view) }
        val ahead = async {
            val source = if (mode == Mode.Live && prefs.ahead != LookAhead.OFF) RadarSource.ahead(view.center, view.zoom, prefs.product) else null
            source?.let { s -> orNull { s.moments(web) }?.let { s to it } }
        }
        val (measured, moments) = when (mode) {
            Mode.Live -> live(choice)
            is Mode.Site -> Station(mode.id, mode.velocity).let { it to it.moments(web) }
            is Mode.Past -> Archive(mode.from, PAST_MINUTES).let { it to it.moments(web) }
        }
        if (moments.isEmpty()) throw WebError(404)
        // The forecast goes on from a mosaic of the same area; it says nothing about the other half of the world.
        val next = ahead.await()?.takeIf { measured is Mosaic || view.center in Mosaic.Region.CONUS }
        val slots = if (mode is Mode.Past) moments.map { Slot(it, false) } else Loop.build(moments, next?.second.orEmpty(), prefs)
        Plan(slots, choice.firstOrNull(), measured, next?.first, extras.await())
    }

    /** The first of the [choice] that has something to show and has not fallen asleep. All but the last build on the same mosaic: when that is down, so are they. */
    private suspend fun live(choice: List<RadarSource>): Pair<RadarSource, List<Moment>> {
        for (source in choice.dropLast(1)) {
            val moments = try { source.moments(web) } catch (e: IOException) { break }
            if (moments.isNotEmpty() && clock() - moments.last().time < ASLEEP) return source to moments
        }
        return choice.last().let { it to it.moments(web) }
    }

    private suspend fun extras(view: Viewport): Map<Layer, Track> = buildMap {
        if (prefs.satellite != SatelliteKind.OFF) Satellite.of(prefs.satellite, view.center).let { s -> orNull { s.moments(web) }?.let { put(Layer.SATELLITE, Track(s, it, if (s.name == "GOES") 1200 else 5400)) } }
        if (Overlay.LIGHTNING in prefs.overlays) Lightning().let { s -> orNull { s.moments(web) }?.let { put(Layer.LIGHTNING, Track(s, it, 2400)) } }
    }

    /** Puts [new] on the timeline, keeping the place on it. */
    private fun settle(new: Plan, view: Viewport) {
        val old = plan
        for (s in new.sources) windows[s] = MapWindow.next(windows[s], view, s.levels, s.grid)
        windows.keys.retainAll(new.sources.toSet())
        missing.retainAll(new.order.toSet())
        frames.keys.retainAll(new.order.toSet() + new.slots.mapNotNull { standIn(new.of(Layer.RADAR, it)!!) })
        plan = new
        readAgain { s ->
            val newest = new.slots.indexOfLast { !it.ahead }
            val index = when {
                s.mode is Mode.Past && old?.measured != new.measured -> 0
                old == null || s.slot == null || old.measured.subject != new.measured.subject || s.index == s.newest -> newest
                else -> s.slot!!.time.let { t -> new.slots.indices.minBy { abs(new.slots[it].time - t) } }
            }
            s.copy(slots = new.slots, newest = newest, index = index, name = new.measured.name, credits = new.sources.map { it.credit }.distinct(), scale = new.measured.scale)
        }
        paints.trySend(Unit)
    }

    /** The picture of [layer] for [slot]. As long as it is on its way, one that shows the same a little earlier or later, or more coarsely, stands in for it. */
    private fun frame(plan: Plan, layer: Layer, slot: Slot): Frame? {
        val wanted = plan.of(layer, slot) ?: return null
        return frames[wanted] ?: if (layer == Layer.RADAR && wanted !in missing) standIn(wanted)?.let(frames::get) else null
    }

    private fun standIn(wanted: Wanted): Wanted? {
        fun apart(other: Wanted) = abs(other.moment.time - wanted.moment.time)
        return frames.keys.filter { it.source.subject == wanted.source.subject && apart(it) <= STAND_IN }.minByOrNull(::apart)
    }

    private suspend fun fetch(plan: Plan) = coroutineScope {
        val gate = Semaphore(PARALLEL)
        val measured = plan.slots.filter { !it.ahead }.mapTo(mutableSetOf()) { plan.of(Layer.RADAR, it)!! }
        val jobs = plan.order.associateWith { w ->
            val window = windows.getValue(w.source)
            if (frames[w]?.window == window) return@associateWith null
            launch {
                val frame = gate.withPermit { picture(w, window) }
                if (frame == null) missing += w else { missing -= w; frames[w] = frame }
                readAgain()
                val slot = _state.value.slot
                if (slot != null && Layer.entries.any { plan.of(it, slot) == w }) paints.trySend(Unit)
            }
        }
        jobs.filterKeys { it in measured }.values.filterNotNull().joinAll()
        if (startsPlaying && plan.slots.size > 1) play()
    }

    /** One picture; a single one missing is no reason to complain. */
    private suspend fun picture(w: Wanted, window: MapWindow): Frame? = twice({ lastFailure = it }) { withContext(compute) { w.source.load(web, w.moment, window) } }

    private fun run() {
        player?.cancel()
        if (!active || !_state.value.playing) return
        player = scope.launch {
            while (true) {
                val s = _state.value
                // It rests on the newest picture and at the end, where one wants to look.
                delay(when (s.index) { s.slots.lastIndex -> 1200L; s.newest -> 600L; else -> (1000 / (pace ?: prefs.speed.framesPerSecond)).toLong() })
                val plan = plan ?: continue
                _state.update { it.copy(index = it.slots.indices.map { i -> (it.index + 1 + i) % it.slots.size }.firstOrNull { i -> frame(plan, Layer.RADAR, plan.slots[i]) != null } ?: it.index) }
                paints.trySend(Unit)
            }
        }
    }

    private fun lut(scale: Scale) = luts.getOrPut(scale) { RadarPalette.of(prefs.colors, scale, tones, prefs.hideWeak) }

    private suspend fun paint() {
        val screen = screen ?: return
        val plan = plan ?: return
        val slot = _state.value.slot ?: return
        for (layer in Layer.entries) {
            val wanted = plan.of(layer, slot)
            val frame = frame(plan, layer, slot)
            // Clouds that are still on their way do not blink; an echo from another time would be wrong.
            if (frame == null && wanted != null && layer != Layer.RADAR) continue
            val window = frame?.let { f -> view?.let { Painter.window(f, it, prefs.smooth) } ?: f.window }
            val look = Look(frame, frame?.let { lut(it.scale) }, prefs.smooth, window)
            if (look == shown[layer]) continue
            if (frame == null || window == null) {
                screen.show(layer, null, null)
            } else {
                val canvas = canvases.getOrPut(layer) { Canvas() }
                val picture = withContext(compute) { canvas.paint(frame, look.lut!!, look.smooth, window) }
                if (screen !== this.screen) return
                screen.show(layer, picture, window)
            }
            shown[layer] = look
        }
    }

    private companion object {
        const val DEBOUNCE = 250L
        const val PARALLEL = 6

        /** Milliseconds between two looks for new pictures. */
        const val NEWS = 60_000L

        /** The first wait after a failure. */
        const val AGAIN = 10_000L

        /** Seconds between two pictures of which one may stand in for the other. */
        const val STAND_IN = 300L

        /** Seconds without a new picture after which a service counts as down. */
        const val ASLEEP = 2700L
        const val PAST_MINUTES = 120
    }
}
