package com.l0gic0l.materialradar.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.map.Eye
import com.l0gic0l.materialradar.map.MapColors
import com.l0gic0l.materialradar.map.Pin
import com.l0gic0l.materialradar.radar.RadarEngine
import com.l0gic0l.materialradar.radar.Still
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.radar.Viewport
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** What a radar widget, or the tile on a watch, is to show. Pictures that were made for something else are of no use to it. */
data class Scene(val at: LatLon, val zoom: Double, val width: Int, val height: Int, val loop: Boolean, val dark: Boolean, val style: String, private val radar: RadarPrefs, val tones: Tones) {
    /** An hour in steps of ten minutes; more would be too much for a widget to hold. In so small a picture the stations add little, for a lot of data. */
    val prefs = radar.copy(sharp = false, length = LoopLength.HOUR, step = LoopStep.COARSE, ahead = LookAhead.OFF, satellite = SatelliteKind.OFF, overlays = emptySet(), autoPlay = false, speed = RadarPrefs().speed, legend = true, rotate = false)
    val view get() = Viewport(at, zoom, width.toFloat(), height.toFloat())

    /** What the map below the radar depends on, and what the whole does, in words that mean the same tomorrow. */
    val land get() = "$at $zoom $width $height ${style.hashCode()}"
    val key get() = "$land $loop $dark $prefs $tones"
}

/** The radar around [place] in the colors of [scheme]. The dot on the place has its name, so that no other name is written across it. */
fun sceneOf(place: Place, zoom: Double, width: Int, height: Int, loop: Boolean, radar: RadarPrefs, scheme: ColorScheme, dark: Boolean): Scene {
    val style = BaseMap.json(radar.map, MapColors.of(radar.map, dark, scheme.surface.toArgb(), scheme.onSurface.toArgb(), scheme.primary.toArgb()), listOf(Pin(place.at, "place", place.name)))
    return Scene(place.at, zoom, width, height, loop, dark, style, radar, Tones(scheme.primary.toArgb(), scheme.tertiary.toArgb(), scheme.error.toArgb(), dark))
}

class Shot(val time: Long, val picture: Bitmap)

/** The pictures of a radar widget: the [map], and what lies over it in the same place and shape, from the oldest to the newest; and when they were [made]. */
class Strip(val map: Bitmap?, val frames: List<Shot>, val credit: String, val dark: Boolean, val made: Long = 0)

/** Pixels per dp for the map and for each of [frames] pictures of the radar, so that together they stay below the [limit] in bytes. */
fun scales(width: Int, height: Int, frames: Int, density: Float, limit: Long): Pair<Float, Float> {
    val share = limit * 0.45 / (4.0 * width * height)
    return minOf(density, sqrt(share).toFloat()) to minOf(1f, sqrt(share / frames).toFloat())
}

/**
 * Makes the pictures of the radar widgets and keeps them on disk, for a widget is drawn again and again while the
 * app is not even running. When something cannot be fetched, the last pictures of the same place stay.
 */
class RadarPictures(
    private val folder: File,
    private val web: Web,
    /** Draws a map of so many pixels per dp. */
    private val map: suspend (style: String, view: Viewport, scale: Float) -> Bitmap?,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    @Serializable
    private data class Kept(val scene: String, val land: String?, val made: Long, val times: List<Long>, val credit: String, val dark: Boolean)

    private val making = Mutex()
    private val _made = MutableStateFlow(0)

    /** Counts up whenever there is something new to [read]. */
    val made: StateFlow<Int> = _made.asStateFlow()

    /** Brings the pictures of widget [number] up to date. False if the radar could not be fetched. */
    suspend fun make(number: Int, scene: Scene, density: Float, limit: Long, force: Boolean = false): Boolean = making.withLock {
        val store = store(number)
        val old = withContext(io) { store.read(KEPT, Kept.serializer()) }
        val same = old?.scene == scene.key
        if (same && !force && clock() - old!!.made < FRESH) return true
        val (sharp, coarse) = scales(scene.width, scene.height, if (scene.loop) 7 else 1, density, limit)
        val land = "${scene.land} $sharp"
        val (stills, ground) = coroutineScope {
            // Without a connection the map may never come, and it may be there already.
            val ground = async { if (old?.land == land) null else withTimeoutOrNull(PATIENCE) { map(scene.style, scene.view, sharp) } }
            radar(scene) to ground.await()
        }
        if (stills.isEmpty() && same) return false
        withContext(io) {
            val home = home(number).apply { mkdirs() }
            for (s in stills) save(File(home, "${s.time}.png"), cut(s, scene, coarse))
            if (ground != null) save(File(home, MAP), ground)
            store.write(KEPT, Kept.serializer(), Kept(scene.key, land.takeIf { ground != null || old?.land == land }, clock(), stills.map { it.time }, stills.lastOrNull()?.credit.orEmpty(), scene.dark))
            val times = stills.mapTo(mutableSetOf()) { "${it.time}.png" }
            home.listFiles()?.filter { it.name[0].isDigit() && it.name !in times }?.forEach { it.delete() }
        }
        _made.update { it + 1 }
        return stills.isNotEmpty()
    }

    /** The pictures of widget [number]; if there is a [scene] they have to be of it, and not of what was wanted before. */
    suspend fun read(number: Int, scene: Scene? = null): Strip? = withContext(io) {
        val kept = store(number).read(KEPT, Kept.serializer())?.takeIf { scene == null || it.scene == scene.key } ?: return@withContext null
        fun picture(name: String): Bitmap? = BitmapFactory.decodeFile(File(home(number), name).path)
        Strip(if (kept.land != null) picture(MAP) else null, kept.times.mapNotNull { t -> picture("$t.png")?.let { Shot(t, it) } }, kept.credit, kept.dark, kept.made)
    }

    fun forget(number: Int) { home(number).deleteRecursively() }

    private fun home(number: Int) = File(folder, "$number")
    private fun store(number: Int) = Store(home(number))
    private fun save(file: File, picture: Bitmap) { file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private suspend fun radar(scene: Scene): List<Still> = coroutineScope {
        val engine = RadarEngine(web, this + Job(coroutineContext.job), compute, clock = clock)
        try {
            engine.configure(scene.prefs, scene.tones)
            engine.stills(scene.view, newest = !scene.loop)
        } catch (e: IOException) {
            emptyList()
        } finally {
            coroutineContext.job.cancelChildren()
        }
    }

    /** The part of [s] that lies on the map of the widget. */
    private fun cut(s: Still, scene: Scene, scale: Float): Bitmap {
        val out = Bitmap.createBitmap((scene.width * scale).roundToInt(), (scene.height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val eye = Eye(scene.at, scene.zoom, 0.0)
        val world = s.window.world.toDouble()
        val corner = FloatArray(2).also { eye.toScreen(s.window.x / world, s.window.y / world, scene.width.toFloat(), scene.height.toFloat(), it) }
        val size = (eye.world / world * scale).toFloat()
        val (left, top) = corner[0] * scale to corner[1] * scale
        val paint = Paint().apply { isFilterBitmap = scene.prefs.smooth; alpha = scene.prefs.opacity * 255 / 100 }
        Canvas(out).drawBitmap(s.picture, null, RectF(left, top, left + s.window.width * size, top + s.window.height * size), paint)
        return out
    }

    private companion object {
        const val KEPT = "strip.json"
        const val MAP = "map.png"

        /** Seconds within which nothing new is to be expected. */
        const val FRESH = 240L

        /** Milliseconds to wait for the map. */
        const val PATIENCE = 20_000L
    }
}
