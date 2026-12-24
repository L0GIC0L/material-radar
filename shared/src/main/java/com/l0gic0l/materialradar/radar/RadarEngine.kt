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
import kotlin.math.roundToInt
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The pictures on the map, from the bottom to the top. */
enum class Layer { SATELLITE, RADAR, LIGHTNING }

/** The map. A [picture][show] is painted over afterwards, so it has to be copied before the call returns. */
interface Screen {
    fun show(layer: Layer, picture: Bitmap?, window: MapWindow?)

    /** Returns when what was shown last can be seen. A map that takes long for that gets fewer pictures. */
    suspend fun drawn() {}
}

/** What is looked at: all radars now, a single one, or how it was. */
sealed interface Mode {
    data object Live : Mode
    data class Site(val id: String, val velocity: Boolean) : Mode
    data class Past(val from: Instant) : Mode {
        companion object {
            /** How much of it is shown. */
            const val MINUTES = 120
        }
    }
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
    /** The picture that can be seen, or the nearer one while the loop is on its way from one to the next. */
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
 * Loads the pictures of the loop for what the map shows, plays them, and paints them, and what lies between them, in
 * the chosen colors. Everything but the painting and the network happens on the thread of [scope].
 */
class RadarEngine(
    private val web: Web,
    private val scope: CoroutineScope,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    /** Steps of five minutes that go by in a second, instead of what the settings say. */
    private val pace: Float? = null,
    /** What the loop plays in step with. */
    private val display: Frames = Frames.OfThisDevice,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val _state = MutableStateFlow(LoopState())
    val state: StateFlow<LoopState> = _state.asStateFlow()
    private val _at = MutableStateFlow(0f)

    /** Where on the timeline the loop is: at a slot, or somewhere on the way from one to the next. */
    val at: StateFlow<Float> = _at.asStateFlow()

    /** The map to paint on; a new one gets everything the last one had. */
    var screen: Screen? = null
        set(value) { field = value; shown.clear(); paints.trySend(Unit) }

    private data class Wanted(val source: RadarSource, val moment: Moment)

    /** Pictures that go with the loop: for each slot the nearest one, if it is within [most] seconds. */
    private class Track(val source: RadarSource, val moments: List<Moment>, val most: Long)

    /** What there is of the radar itself, from the [source] that has it. The [best] one would have it if every service were up. */
    private class Measured(val best: RadarSource?, val source: RadarSource, val moments: List<Moment>)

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
    private data class Look(val one: Frame?, val other: Frame?, val share: Float, val shades: IntArray?, val smooth: Boolean, val window: MapWindow?) {
        override fun equals(other: Any?) = other is Look && other.one === one && other.other === this.other && other.share == share && other.shades === shades && other.smooth == smooth && other.window == window
        override fun hashCode() = System.identityHashCode(one)
    }

    /** Where colors become a picture. */
    private class Canvas {
        private var colors = IntArray(0)
        private var picture: Bitmap? = null

        suspend fun paint(window: MapWindow, fill: suspend (IntArray) -> Unit): Bitmap {
            val w = window.width
            val h = window.height
            if (colors.size != w * h) colors = IntArray(w * h)
            fill(colors)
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

    /** What those who add something to the radar have. It holds until they say something else, even if they do not answer for a while. */
    private val said = mutableMapOf<RadarSource, List<Moment>>()

    /** The pictures that could not be had when they were last asked for. */
    private val missing = mutableSetOf<Wanted>()

    /** Those of each layer that are there, in the order of time. */
    private val stops = mutableMapOf<Layer, List<Stop>>()
    private val sketches = Sketches(scope, compute)
    private val shades = mutableMapOf<Scale, IntArray>()
    private val canvases = mutableMapOf<Layer, Canvas>()
    private val shown = mutableMapOf<Layer, Look>()
    private val paints = Channel<Unit>(Channel.CONFLATED)
    private val painting = Mutex()
    private val head = Playhead()

    /** Whether the loop stays at a picture, also if there is none to be had, and is not on its way between two. */
    private var resting = true
    private var loader: Job? = null

    /** Gets the pictures that nobody waits for. */
    private var rest: Job? = null

    /** Moves the loop, whether it plays or only comes to rest. */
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
        if (repaint) { shades.clear(); readAgain() }
        if (plan == null) startsPlaying = prefs.autoPlay else if (prefs.autoPlay != old.autoPlay) if (prefs.autoPlay) play() else pause()
        if (prefs.glide != old.glide) run()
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
        val playing = _state.value.playing
        halt()
        // It does not go back for the picture it has just left.
        if (playing) land(plan?.let { stops(it, Layer.RADAR) }?.firstOrNull { it.time >= head.time }?.index ?: _state.value.index)
    }

    /** Turns to a picture. */
    fun seek(index: Int) {
        halt()
        land(index.coerceIn(0, (_state.value.slots.size - 1).coerceAtLeast(0)))
    }

    fun step(by: Int) = seek(_state.value.index + by)

    /** Follows a finger on the timeline, also between two pictures. */
    fun scrub(at: Float) {
        halt()
        val slots = _state.value.slots
        if (slots.isEmpty()) return
        val to = at.coerceIn(0f, slots.lastIndex.toFloat())
        if (!prefs.glide) return rest(to.roundToInt())
        resting = false
        move(Loop.time(slots, to))
        paints.trySend(Unit)
    }

    /** The finger is gone. */
    fun release() { if (!resting && !_state.value.playing) land(_state.value.index) }

    private fun halt() {
        startsPlaying = false
        _state.update { it.copy(playing = false) }
        player?.cancel()
        head.fade = 0f
    }

    /** Stays at the picture [index]. */
    private fun rest(index: Int) {
        resting = true
        head.fade = 0f
        _state.value.slots.getOrNull(index)?.let { head.time = it.time.toDouble() }
        _at.value = index.toFloat()
        name(index)
        paints.trySend(Unit)
    }

    /** Comes to rest at the picture [index]. If it is not far it glides there; else there is nothing to be seen on the way. */
    private fun land(index: Int) {
        val to = _state.value.slots.getOrNull(index) ?: return
        val way = abs(index - _at.value)
        if (!active || !prefs.glide || way == 0f || way > 1) return rest(index)
        val from = head.time
        resting = false
        name(index)
        player = scope.launch {
            val beat = Beat(display)
            var gone = beat.next()
            while (gone < way * LANDING) {
                head.time = from + (to.time - from) * gone / (way * LANDING)
                _at.value = Loop.place(_state.value.slots, head.time)
                paint(beat::wait)
                gone += beat.next()
            }
            rest(index)
            paint(beat::wait)
        }
    }

    /** The loop is at [time]. */
    private fun move(time: Double) {
        val slots = _state.value.slots
        head.time = time
        _at.value = Loop.place(slots, time)
        name(plan?.let { Sketches.nearest(stops(it, Layer.RADAR), time) }?.index ?: _at.value.roundToInt())
    }

    private fun name(index: Int) { if (index != _state.value.index) _state.update { it.copy(index = index) } }

    /** Whether the picture on the map shows a point. Only then it is dry where there is nothing to [read]. */
    fun covers(at: LatLon): Boolean = under(at) != null

    /** The picture on the map, and where in it a point is. */
    private fun under(at: LatLon): Pair<Frame, Int>? {
        val slot = _state.value.slot ?: return null
        val frame = plan?.let { frame(it, slot) } ?: return null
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
            val frame = frame(plan, slot) ?: return@map 0
            val i = frame.window.index(at)
            if (i < 0) 0 else shades(frame.scale)[(frame.data[i].toInt() and 0xFF) * 16].let { if (it ushr 24 == 0) 0 else it }
        }
    }

    /** The loop as pictures of their own for somewhere without a map, such as a widget: what could be loaded, from the oldest to the newest. */
    suspend fun stills(view: Viewport, newest: Boolean = false): List<Still> = coroutineScope {
        val measured = measured(view)
        val source = measured.source
        val window = MapWindow.around(view, source.levels, source.grid)
        val colors = shades(source.scale)
        val gate = Semaphore(PARALLEL)
        Loop.build(measured.moments, emptyList(), prefs).let { if (newest) it.takeLast(1) else it }.map { slot ->
            async {
                val frame = gate.withPermit { picture(Wanted(source, slot.moment), window) } ?: return@async null
                Still(slot.time, withContext(compute) { Canvas().paint(window) { Painter.paint(Painter.sheet(frame, window, prefs.smooth, prefs.hideWeak), colors, it) } }, window, source.credit)
            }
        }.awaitAll().filterNotNull()
    }

    /** Lets go of the pictures while the app is out of sight; they come back from the cache on disk. */
    fun forget() {
        if (active) return
        frames.clear()
        canvases.clear()
        tidy()
        readAgain()
    }

    /** Finds out what there is to see now, and lets everyone know who has read from it. */
    private fun readAgain(change: (LoopState) -> LoopState = { it }) {
        stops.clear()
        _state.update { s ->
            fun those(test: Plan.(Slot) -> Boolean): Set<Int> = plan?.run { slots.indices.filterTo(mutableSetOf()) { test(slots[it]) } }.orEmpty()
            change(s).copy(
                loaded = those { slot -> of(Layer.RADAR, slot)!!.let { w -> frames[w]?.window.let { it != null && it == windows[w.source] } } },
                seen = those { slot -> frame(this, slot).let { it != null && it.window.index(view!!.center) >= 0 } },
                edition = s.edition + 1,
            )
        }
    }

    /** Lets go of what was worked out from pictures that are gone. */
    private fun tidy() = sketches.keep(frames.values)

    private fun restart(wait: Long) {
        loader?.cancel()
        if (!active || view == null) return
        loader = scope.launch {
            delay(wait)
            var again = AGAIN
            while (true) {
                load(this)
                // A lost connection is often back at once; a service that is down gets more and more time.
                if (_state.value.problem == null) again = AGAIN
                delay(if (_state.value.problem == null) NEWS else again)
                again = minOf(again * 2, NEWS)
            }
        }
    }

    /** Looks for what is new. What the next look does not have to wait for goes on in the [background]. */
    private suspend fun load(background: CoroutineScope) {
        val view = view ?: return
        _state.update { it.copy(loading = true) }
        lastFailure = null
        try {
            coroutineScope {
                val others = launch { ask(view) }
                val measured = measured(view)
                // The radar waits for nobody else; whoever is late joins in later.
                if (withTimeoutOrNull(GRACE) { others.join() } == null) {
                    val before = said.toMap()
                    background.bring(plan(measured, view), view)
                    others.join()
                    if (said == before) return@coroutineScope
                }
                background.bring(plan(measured, view), view)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            readAgain { it.copy(loading = false, problem = Problem.of(e)) }
        }
    }

    /** Asks who measures the rain what they have. */
    private suspend fun measured(view: Viewport): Measured {
        val mode = _state.value.mode
        val choice = if (mode == Mode.Live) choice(view) else emptyList()
        val (source, moments) = when (mode) {
            Mode.Live -> live(choice)
            is Mode.Site -> Station(mode.id, mode.velocity).let { it to it.moments(web) }
            is Mode.Past -> Archive(mode.from, Mode.Past.MINUTES).let { it to it.moments(web) }
        }
        if (moments.isEmpty()) throw WebError(404)
        return Measured(choice.firstOrNull(), source, moments)
    }

    /** Asks those who add something to the radar. */
    private suspend fun ask(view: Viewport) = coroutineScope {
        for (source in listOfNotNull(ahead(view)) + extras(view).values) launch { orNull { source.moments(web) }?.let { said[source] = it } }
    }

    private fun ahead(view: Viewport): RadarSource? =
        if (_state.value.mode == Mode.Live && prefs.ahead != LookAhead.OFF) RadarSource.ahead(view.center, view.zoom, prefs.product) else null

    private fun extras(view: Viewport): Map<Layer, RadarSource> = if (_state.value.mode is Mode.Past) emptyMap() else buildMap {
        if (prefs.satellite != SatelliteKind.OFF) put(Layer.SATELLITE, Satellite.of(prefs.satellite, view.center))
        if (Overlay.LIGHTNING in prefs.overlays) put(Layer.LIGHTNING, Lightning())
    }

    /** Lines up what was [measured] with what the others have. */
    private fun plan(measured: Measured, view: Viewport): Plan {
        // The forecast goes on from a mosaic of the same area; it says nothing about the other half of the world.
        val ahead = ahead(view)?.takeIf { it in said && (measured.source is Mosaic || view.center in Mosaic.Region.CONUS) }
        val slots = if (_state.value.mode is Mode.Past) measured.moments.map { Slot(it, false) } else Loop.build(measured.moments, said[ahead].orEmpty(), prefs)
        val extras = extras(view).filterValues { it in said }.mapValues { (_, s) -> Track(s, said.getValue(s), when (s.name) { "Lightning" -> 2400; "GOES" -> 1200; else -> 5400 }) }
        return Plan(slots, measured.best, measured.source, ahead, extras)
    }

    /** Puts [plan] on the timeline and gets the pictures of the radar. Those of the others follow, and are not waited for. */
    private suspend fun CoroutineScope.bring(plan: Plan, view: Viewport) {
        rest?.cancel()
        settle(plan, view)
        val (radar, others) = plan.order.partition { it.source == plan.measured }
        fetch(radar)
        readAgain { s -> s.copy(problem = if (s.loaded.any { it <= s.newest }) null else lastFailure?.let(Problem::of)) }
        if (startsPlaying && plan.slots.size > 1) play()
        rest = launch {
            fetch(others)
            // Whatever has stood in is no longer needed.
            frames.keys.retainAll(plan.order.toSet())
            tidy()
            readAgain { it.copy(loading = false) }
        }
    }

    /** The first of the [choice] that has something to show and has not fallen asleep. All but the last build on the same mosaic: when that is down, so are they. */
    private suspend fun live(choice: List<RadarSource>): Pair<RadarSource, List<Moment>> {
        for (source in choice.dropLast(1)) {
            val moments = try { source.moments(web) } catch (e: IOException) { break }
            if (moments.isNotEmpty() && clock() - moments.last().time < ASLEEP) return source to moments
        }
        return choice.last().let { it to it.moments(web) }
    }

    /** Puts [new] on the timeline, keeping the place on it. */
    private fun settle(new: Plan, view: Viewport) {
        val old = plan
        for (s in new.sources) windows[s] = MapWindow.next(windows[s], view, s.levels, s.grid)
        windows.keys.retainAll(new.sources.toSet())
        missing.retainAll(new.order.toSet())
        frames.keys.retainAll(new.order.toSet() + new.slots.mapNotNull { standIn(new.of(Layer.RADAR, it)!!) })
        plan = new
        val was = _state.value
        val newest = new.slots.indexOfLast { !it.ahead }
        val between = _at.value != was.index.toFloat()
        val index = when {
            was.mode is Mode.Past && old?.measured != new.measured -> 0
            old == null || was.slot == null || old.measured.subject != new.measured.subject || was.index == was.newest && !between -> newest
            // On its way the loop goes on from the same time, so that nothing jumps.
            between -> null
            else -> was.slot!!.time.let { t -> new.slots.indices.minBy { abs(new.slots[it].time - t) } }
        }
        readAgain { it.copy(loading = true, slots = new.slots, newest = newest, index = index ?: 0, name = new.measured.name, credits = new.sources.map { s -> s.credit }.distinct(), scale = new.measured.scale) }
        if (index != null) head.time = new.slots[index].time.toDouble()
        move(head.time)
        // Whatever was coming to rest is there now.
        if (!was.playing && player?.isActive == true) { player?.cancel(); resting = true }
        if (resting) rest(index ?: _state.value.index)
        paints.trySend(Unit)
    }

    /** The picture of the radar for [slot]. As long as it is on its way, one that shows the same a little earlier or later, or more coarsely, stands in for it. */
    private fun frame(plan: Plan, slot: Slot): Frame? {
        val wanted = plan.of(Layer.RADAR, slot)!!
        return frames[wanted] ?: if (wanted !in missing) standIn(wanted)?.let(frames::get) else null
    }

    private fun standIn(wanted: Wanted): Wanted? {
        fun apart(other: Wanted) = abs(other.moment.time - wanted.moment.time)
        return frames.keys.filter { it.source.subject == wanted.source.subject && apart(it) <= STAND_IN }.minByOrNull(::apart)
    }

    private fun stops(plan: Plan, layer: Layer): List<Stop> = stops.getOrPut(layer) {
        if (layer == Layer.RADAR) plan.slots.mapIndexedNotNull { i, s -> frame(plan, s)?.let { Stop(s.time, it, i, s.ahead) } }
        else plan.extras[layer]?.let { t -> t.moments.mapNotNull { m -> frames[Wanted(t.source, m)]?.let { Stop(m.time, it) } } }.orEmpty()
    }

    /** Gets those of the [wanted] pictures that are not there yet. */
    private suspend fun fetch(wanted: List<Wanted>) = coroutineScope {
        val gate = Semaphore(PARALLEL)
        for (w in wanted) {
            val window = windows.getValue(w.source)
            if (frames[w]?.window == window) continue
            launch {
                val frame = gate.withPermit { picture(w, window) }
                if (frame == null) missing += w else { missing -= w; frames[w] = frame }
                readAgain()
                paints.trySend(Unit)
            }
        }
    }

    /** One picture; a single one missing is no reason to complain. */
    private suspend fun picture(w: Wanted, window: MapWindow): Frame? = twice({ lastFailure = it }) { withContext(compute) { w.source.load(web, w.moment, window) } }

    private fun run() {
        player?.cancel()
        if (!_state.value.playing) { if (!resting) rest(_state.value.index); return }
        if (!active) return
        resting = false
        player = scope.launch { if (prefs.glide) glide() else hop() }
    }

    /** Plays the loop as one movement. */
    private suspend fun glide() {
        val beat = Beat(display)
        plan?.let { beat.rest(head.rest(stops(it, Layer.RADAR))) }
        while (true) {
            val rest = play(beat.next())
            paint {
                prepare()
                beat.wait()
            }
            if (rest > 0) beat.rest(rest)
        }
    }

    /** Plays the loop picture by picture. */
    private suspend fun hop() {
        fun stops() = plan?.let { stops(it, Layer.RADAR) }.orEmpty()
        fun next(stops: List<Stop>) = stops.firstOrNull { it.time > head.time } ?: stops.firstOrNull()
        while (true) {
            val stops = stops()
            val here = Sketches.nearest(stops, head.time)
            val next = next(stops)
            delay(head.rest(stops).takeIf { it > 0 } ?: if (here == null || next == null) Playhead.NEWEST else Playhead.leg(here, next, stops, speed).toLong())
            next(stops())?.let { move(it.time.toDouble()) }
            paints.trySend(Unit)
        }
    }

    private val speed get() = pace ?: prefs.speed.pace

    private fun play(ms: Double): Long {
        val plan = plan ?: return Playhead.NEWEST
        return head.go(ms, stops(plan, Layer.RADAR), speed).also { move(head.time) }
    }

    /** Has done what the step after this one will need, as long as there is time for it. */
    private fun prepare() {
        val plan = plan ?: return
        val stops = stops(plan, Layer.RADAR)
        if (stops.size < 2) return
        val next = stops.indexOfFirst { it.time > head.time }.takeIf { it in 0 until stops.lastIndex } ?: 0
        val time = (stops[next].time + stops[next + 1].time) / 2.0
        for (layer in Layer.entries) scene(plan, layer, time)?.let { sketches.of(it, window(plan, layer), prefs.smooth, prefs.hideWeak) }
    }

    private fun shades(scale: Scale) = shades.getOrPut(scale) { Painter.shades(RadarPalette.of(prefs.colors, scale, tones, prefs.hideWeak), scale) }

    /** The part of the world to paint a layer for. All of its pictures share it, or the map might show one of them where the last one was. */
    private fun window(plan: Plan, layer: Layer): MapWindow {
        val source = if (layer == Layer.RADAR) plan.measured else plan.extras.getValue(layer).source
        val own = windows.getValue(source)
        return view?.let { Painter.window(own, source.scale, it, prefs.smooth) } ?: own
    }

    /** What a layer shows at a time. */
    private fun scene(plan: Plan, layer: Layer, time: Double): Scene? =
        sketches.scene(stops(plan, layer), time, prefs.glide && layer != Layer.LIGHTNING, if (layer == Layer.RADAR) Long.MAX_VALUE else plan.extras[layer]?.most ?: return null)

    /** What a layer shows now. */
    private fun scene(plan: Plan, layer: Layer): Scene? {
        if (layer == Layer.RADAR && resting) return _state.value.slot?.let { frame(plan, it) }?.let { Scene(it) }
        if (head.fade == 0f) return scene(plan, layer, head.time)
        val stops = stops(plan, Layer.RADAR)
        fun at(time: Double) = scene(plan, layer, time)?.let { if (it.other != null && it.share > 0.5f) it.other else it.one }
        val last = at(head.end)
        val first = at(stops.first().time.toDouble())
        return if (last == null || first == null || last === first) (if (head.fade < 0.5f) last else first)?.let { Scene(it) } else Scene(last, first, head.fade)
    }

    /** Paints what there is to see, and puts it on the map when that is done with the last one and it is time for it. */
    private suspend fun paint(due: suspend () -> Unit = {}) = painting.withLock {
        val screen = screen
        val plan = plan
        if (screen == null || plan == null) { due(); return }
        val ready = Layer.entries.mapNotNull { layer ->
            val scene = scene(plan, layer)
            // Clouds that are still on their way do not blink; an echo from another time would be wrong.
            if (scene == null && plan.extras[layer]?.let { Loop.nearest(it.moments, head.time.toLong(), it.most) } != null) return@mapNotNull null
            val shades = scene?.let { shades(it.one.scale) }
            val window = scene?.let { window(plan, layer) }
            val look = Look(scene?.one, scene?.other, scene?.share ?: 0f, shades, prefs.smooth, window)
            if (look == shown[layer]) return@mapNotNull null
            val picture = if (scene == null || shades == null || window == null) null else {
                val sketch = sketches.of(scene, window, prefs.smooth, prefs.hideWeak)
                val canvas = canvases.getOrPut(layer) { Canvas() }
                withContext(compute) { canvas.paint(window) { sketch.paint(shades, it) } }
            }
            Triple(layer, look, picture)
        }
        screen.drawn()
        due()
        if (screen !== this.screen) return
        for ((layer, look, picture) in ready) {
            screen.show(layer, picture, look.window)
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

        /** Milliseconds the others have left to answer once the radar has. */
        const val GRACE = 1_000L

        /** Seconds between two pictures of which one may stand in for the other. */
        const val STAND_IN = 300L

        /** Seconds without a new picture after which a service counts as down. */
        const val ASLEEP = 2700L

        /** Milliseconds from one picture to the next when it is not the loop that moves. */
        const val LANDING = 200
    }
}
