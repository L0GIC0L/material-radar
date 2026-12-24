package com.l0gic0l.materialradar.map

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Camera
import com.l0gic0l.materialradar.radar.Screen
import com.l0gic0l.materialradar.radar.Sign
import com.l0gic0l.materialradar.radar.Viewport
import kotlinx.coroutines.channels.Channel

/** Somewhere to go; what is null stays as it is. */
internal data class Move(val at: LatLon? = null, val zoom: Double? = null, val by: Double = 0.0, val north: Boolean = false, val animated: Boolean = true)

/** What is drawn over the map, ready for it: GeoJSON, and which small pictures it needs. */
data class Drawing(val json: String = BaseMap.NOTHING, val signs: Set<Pair<Sign, Int>> = emptySet())

/** The map as the rest of the app sees it: what it is to show, where it is, and what was touched. A [MapHost] puts it on the screen. */
@Stable
class MapState(start: Camera) {
    /** Where the map is, also while it moves. */
    var eye by mutableStateOf(Eye(start.at, start.zoom, 0.0))
        private set
    var size by mutableStateOf<DpSize?>(null)
        private set

    /** The style of the map, see [BaseMap.json]. */
    var style by mutableStateOf("")
    var marks by mutableStateOf(Drawing())
    var night by mutableStateOf(BaseMap.NOTHING)
    var pins by mutableStateOf(BaseMap.NOTHING)
    var alerts by mutableStateOf(false)
    var opacity by mutableStateOf(0.85f)
    var smooth by mutableStateOf(true)
    var turns by mutableStateOf(false)

    /** Takes a picture of what can be seen, while there is a map to see. */
    var picture by mutableStateOf<(suspend () -> Bitmap?)?>(null)

    /** Called when the map came to rest, when it was touched, and when there is one to paint on or no longer. */
    var onRest: (Viewport) -> Unit = {}
    var onTap: (LatLon) -> Unit = {}
    var onHold: (LatLon) -> Unit = {}
    var onScreen: (Screen?) -> Unit = {}

    internal val moves = Channel<Move>(Channel.UNLIMITED)

    val camera: Camera get() = Camera(eye.center, eye.zoom)
    val viewport: Viewport? get() = size?.let { eye.viewport(it.width.value, it.height.value) }

    fun go(at: LatLon, zoom: Double? = null, animated: Boolean = true) {
        // As long as there is no map on the screen, this is simply where it will start.
        if (size == null) eye = Eye(at, zoom ?: eye.zoom, 0.0) else moves.trySend(Move(at, zoom, animated = animated))
    }
    fun zoom(by: Double, animated: Boolean = true) { moves.trySend(Move(by = by, animated = animated)) }
    fun north() { moves.trySend(Move(north = true)) }

    internal fun moved(eye: Eye) { this.eye = eye }
    internal fun sized(size: DpSize) { if (size != this.size && size.width.value > 0 && size.height.value > 0) { this.size = size; rested() } }
    internal fun rested() { viewport?.let(onRest) }
}

/** Shows maps. The app uses MapLibre; tests, which have no graphics chip, use a stand-in. */
interface MapHost {
    /** While it is not [visible], the map stays but does no work. */
    @Composable
    fun Map(state: MapState, visible: Boolean, modifier: Modifier)

    /** A picture of the map, or null if there is none to be had. */
    suspend fun still(style: String, view: Viewport, density: Float): Bitmap?
}

val LocalMapHost = staticCompositionLocalOf<MapHost?> { null }
