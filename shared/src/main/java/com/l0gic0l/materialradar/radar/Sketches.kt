package com.l0gic0l.materialradar.radar

import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A picture that is there: the [time] it shows, and its place on the timeline. */
internal class Stop(val time: Long, val frame: Frame, val index: Int = -1, val ahead: Boolean = false)

/** What there is to see: a frame, or two of them and how far it is from [one] to the [other]. */
internal class Scene(val one: Frame, val other: Frame? = null, val share: Float = 0f, val motion: Deferred<Motion?>? = null)

/**
 * What it takes to paint pictures and what lies between them: worked out where there is time for it, best before it is
 * needed, and kept as long as it may be needed again. All of it has to be asked for on the thread of [scope].
 */
internal class Sketches(private val scope: CoroutineScope, private val compute: CoroutineDispatcher) {
    // Two frames are the same only if they are one and the same object.
    private data class Cut(val frame: Frame, val window: MapWindow, val smooth: Boolean, val hideWeak: Boolean)

    /** Only the last few, as one for a whole screen takes megabytes. */
    private val sheets = object : LinkedHashMap<Cut, Deferred<Sheet>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Cut, Deferred<Sheet>>?) = size > SHEETS
    }
    private val motions = mutableMapOf<Pair<Frame, Frame>, Deferred<Motion?>>()

    /**
     * What there was to see at a [time] between two of the [stops], as far as one of them is not more than [most]
     * seconds away. Without [glide], and where two pictures have nothing to do with each other, that is the nearer one.
     */
    fun scene(stops: List<Stop>, time: Double, glide: Boolean, most: Long = Long.MAX_VALUE): Scene? {
        val i = stops.indexOfLast { it.time <= time }
        val a = stops.getOrNull(i)
        val b = stops.getOrNull(i + 1)
        val near = nearest(listOfNotNull(a, b), time)?.takeIf { abs(it.time - time) <= most } ?: return null
        if (!glide || a == null || b == null || a.time.toDouble() == time || a.frame === b.frame || a.frame.scale != b.frame.scale || (b.time - a.time) / 2 > most) return Scene(near.frame)
        return Scene(a.frame, b.frame, ((time - a.time) / (b.time - a.time)).toFloat(), motion(stops, i))
    }

    /** How it moves from one of the [stops] to the next, found with the help of how it has moved until then. */
    private fun motion(stops: List<Stop>, i: Int): Deferred<Motion?>? {
        val a = stops[i]
        val b = stops[i + 1]
        motions[a.frame to b.frame]?.let { return it }
        // A forecast has its storms somewhere else, which is no movement: they go on as measured, and fade into those.
        val onwards = b.ahead && !a.ahead
        // How they moved in a minute or two does not say where they are in a quarter of an hour.
        val last = if (onwards) (i - 1 downTo 0).firstOrNull { a.time - stops[it].time >= LONG } ?: (i - 1) else i - 1
        val c = stops.getOrNull(last)?.takeIf { it.frame !== a.frame }
        val times = if (c == null) 1f else (b.time - a.time).toFloat() / (a.time - c.time)
        if (onwards) {
            val before = if (c == null) return null else motions.getOrPut(c.frame to a.frame) { scope.async(compute) { Motion.between(c.frame, a.frame) } }
            return motions.getOrPut(a.frame to b.frame) { scope.async(compute) { before.await()?.goingOn(times) } }
        }
        val before = c?.let { motions[it.frame to a.frame] }
        return motions.getOrPut(a.frame to b.frame) { scope.async(compute) { Motion.between(a.frame, b.frame, before?.await(), times) } }
    }

    /** Begins to work out what it takes to paint [scene] on a [window], unless that is there. */
    fun of(scene: Scene, window: MapWindow, smooth: Boolean, hideWeak: Boolean): Sketch {
        fun sheet(frame: Frame) = sheets.getOrPut(Cut(frame, window, smooth, hideWeak)) { scope.async(compute) { Painter.sheet(frame, window, smooth, hideWeak) } }
        return Sketch(sheet(scene.one), scene.other?.let(::sheet), scene.share, scene.motion)
    }

    /** Lets go of everything that has to do with other pictures than these. */
    fun keep(frames: Collection<Frame>) {
        val these = frames.toSet()
        sheets.keys.retainAll { it.frame in these }
        motions.keys.retainAll { it.first in these && it.second in these }
    }

    class Sketch(private val one: Deferred<Sheet>, private val other: Deferred<Sheet>?, private val share: Float, private val motion: Deferred<Motion?>?) {
        /** Fills [out], with as many hands as there are. */
        suspend fun paint(shades: IntArray, out: IntArray) = coroutineScope {
            val a = one.await()
            val glide = other?.let { Glide(a, it.await(), motion?.await()?.on(a.window), share) }
            for (rows in bands(a.window.height)) launch { if (glide == null) Painter.paint(a, shades, out, rows) else glide.paint(shades, out, rows) }
        }

        /** More of them than there are hands, as some hands are slower. */
        private fun bands(height: Int): List<IntRange> {
            val band = (height / BANDS / Motion.BLOCK + 1) * Motion.BLOCK
            return (0 until height step band).map { it until minOf(it + band, height) }
        }
    }

    companion object {
        private const val SHEETS = 10
        private const val BANDS = 8

        /** Seconds from which on one can tell from two pictures where things are going. */
        private const val LONG = 240

        fun nearest(stops: List<Stop>, time: Double): Stop? = stops.minByOrNull { abs(it.time - time) }
    }
}
