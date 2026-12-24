package com.l0gic0l.materialradar.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.radar.Layer
import com.l0gic0l.materialradar.radar.MapWindow
import com.l0gic0l.materialradar.radar.Marks
import com.l0gic0l.materialradar.radar.Screen
import com.l0gic0l.materialradar.radar.Viewport
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngQuad
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshotter
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.ImageSource

/**
 * Maps drawn by MapLibre. Where a swipe goes back, as on a watch, a map that [keeps] every touch it gets can be moved
 * all the same. Then something above it has to leave room for going back.
 */
class LibreMap(context: Context, private val keeps: Boolean = false) : MapHost {
    private val app = context.applicationContext

    @Composable
    override fun Map(state: MapState, visible: Boolean, modifier: Modifier) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val view = remember {
            MapLibre.getInstance(app)
            val options = MapLibreMapOptions.createFromAttributes(context)
                // A texture can be faded, clipped and moved like everything else on the screen.
                .textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(false).tiltGesturesEnabled(false)
                .minZoomPreference(1.5).maxZoomPreference(14.0).foregroundLoadColor(0).camera(state.eye.position())
            MapView(context, options).apply { onCreate(null); if (keeps) keepTouches() }
        }
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var style by remember { mutableStateOf<Style?>(null) }
        // The last frame that was drawn, until someone has asked for it.
        val frames = remember { Channel<Unit>(Channel.CONFLATED) }

        Living(view, visible)
        DisposableEffect(view) {
            view.addOnDidFinishRenderingFrameListener(MapView.OnDidFinishRenderingFrameListener { _, _, _ -> frames.trySend(Unit) })
            view.getMapAsync { m ->
                m.addOnCameraMoveListener { state.moved(m.eye()) }
                m.addOnCameraIdleListener { state.moved(m.eye()); state.rested() }
                m.addOnMapClickListener { state.onTap(LatLon(it.latitude, it.longitude)); true }
                m.addOnMapLongClickListener { state.onHold(LatLon(it.latitude, it.longitude)); true }
                map = m
                state.picture = { suspendCancellableCoroutine { c -> m.snapshot { if (c.isActive) c.resume(it) } } }
            }
            onDispose { state.onScreen(null); state.picture = null }
        }

        AndroidView({ view }, modifier.onSizeChanged { state.sized(with(density) { DpSize(it.width.toDp(), it.height.toDp()) }) })

        LaunchedEffect(map, state.style) {
            val m = map ?: return@LaunchedEffect
            if (state.style.isEmpty()) return@LaunchedEffect
            style = null
            state.onScreen(null)
            m.setStyle(Style.Builder().fromJson(state.style)) { s ->
                style = s
                state.onScreen(LibreScreen(s, state, frames))
            }
        }
        LaunchedEffect(map, state.turns) { map?.uiSettings?.isRotateGesturesEnabled = state.turns; if (!state.turns) map?.takeIf { it.cameraPosition.bearing != 0.0 }?.let { state.north() } }
        LaunchedEffect(style, state.marks) {
            val s = style ?: return@LaunchedEffect
            for ((sign, color) in state.marks.signs) {
                val name = sign.name + Marks.hex(color)
                if (s.getImage(name) == null) s.addImage(name, Signs.picture(sign, color, density.density).apply { setDensity((160 * density.density).toInt()) })
            }
            s.data(BaseMap.MARKS, state.marks.json)
        }
        LaunchedEffect(style, state.night) { style?.data(BaseMap.NIGHT, state.night) }
        LaunchedEffect(style, state.pins) { style?.data(BaseMap.PINS, state.pins) }
        LaunchedEffect(style, state.alerts) { style?.getLayer(BaseMap.ALERTS)?.setProperties(PropertyFactory.visibility(if (state.alerts) Property.VISIBLE else Property.NONE)) }
        LaunchedEffect(style, state.opacity, state.smooth) { style?.let { s -> for (l in Layer.entries) s.getLayer(l.id)?.setProperties(*look(l, state)) } }
        LaunchedEffect(map) {
            val m = map ?: return@LaunchedEffect
            for (move in state.moves) {
                val now = m.cameraPosition
                val zoom = (move.zoom ?: now.zoom) + move.by
                val to = CameraPosition.Builder(now).target(move.at?.let { LatLng(it.lat, it.lon) } ?: now.target).zoom(zoom).bearing(if (move.north) 0.0 else now.bearing).build()
                val update = CameraUpdateFactory.newCameraPosition(to)
                if (move.animated) m.animateCamera(update, 700) else m.moveCamera(update)
            }
        }
    }

    /** The view follows the life of the screen, and rests while it is covered. */
    @Composable
    private fun Living(view: MapView, visible: Boolean) {
        val owner = LocalLifecycleOwner.current
        val awake = remember { Awake(view) }
        DisposableEffect(owner, visible) {
            val observer = LifecycleEventObserver { source, _ -> awake.set(visible && source.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
            owner.lifecycle.addObserver(observer)
            awake.set(visible && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        DisposableEffect(view) { onDispose { awake.set(false); view.onDestroy() } }
    }

    private class Awake(private val view: MapView) {
        private var on = false
        fun set(value: Boolean) {
            if (value == on) return
            on = value
            if (value) { view.onStart(); view.onResume() } else { view.onPause(); view.onStop() }
        }
    }

    override suspend fun still(style: String, view: Viewport, density: Float): Bitmap? = suspendCancellableCoroutine { c ->
        MapLibre.getInstance(app)
        val options = MapSnapshotter.Options(view.width.toInt(), view.height.toInt()).withPixelRatio(density).withLogo(false).withAttribution(false).withStyleJson(style).withCameraPosition(Eye(view.center, view.zoom, 0.0).position())
        val shot = MapSnapshotter(app, options)
        shot.start({ if (c.isActive) c.resume(it.bitmap) }, { if (c.isActive) c.resume(null) })
        c.invokeOnCancellation { android.os.Handler(app.mainLooper).post(shot::cancel) }
    }
}

/** Asks whatever the view lies in not to take a finger away that came down on it. */
@SuppressLint("ClickableViewAccessibility")
fun View.keepTouches() = setOnTouchListener { v, e ->
    if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
    false
}

private fun Eye.position() = CameraPosition.Builder().target(LatLng(center.lat, center.lon)).zoom(zoom).bearing(bearing).tilt(0.0).build()
private fun MapLibreMap.eye() = cameraPosition.let { Eye(LatLon(it.target?.latitude ?: 0.0, it.target?.longitude ?: 0.0), it.zoom, it.bearing) }
private fun Style.data(source: String, json: String) { getSourceAs<GeoJsonSource>(source)?.setGeoJson(json) }

private val Layer.id get() = "picture-${name.lowercase()}"

private fun look(layer: Layer, state: MapState) = arrayOf(
    PropertyFactory.rasterOpacity(if (layer == Layer.SATELLITE) 1f else state.opacity),
    PropertyFactory.rasterResampling(if (state.smooth) Property.RASTER_RESAMPLING_LINEAR else Property.RASTER_RESAMPLING_NEAREST),
    PropertyFactory.rasterFadeDuration(0f),
)

/** Paints the pictures of the radar on the map, right below the roads. MapLibre copies a picture as it takes it. */
private class LibreScreen(private val style: Style, private val state: MapState, private val frames: ReceiveChannel<Unit>) : Screen {
    private val windows = mutableMapOf<Layer, MapWindow>()

    /** Whether something was changed that no frame has shown so far. */
    private var changed = false

    /** While the map is out of sight it draws nothing, and nobody should wait for it for long. */
    override suspend fun drawn() {
        if (changed) withTimeoutOrNull(PATIENCE) { frames.receive() }
        changed = false
    }

    override fun show(layer: Layer, picture: Bitmap?, window: MapWindow?) {
        if (!style.isFullyLoaded && style.getLayer(BaseMap.ROADS) == null) return
        // What was drawn until now is without this.
        frames.tryReceive()
        changed = true
        if (picture == null || window == null) {
            style.getLayer(layer.id)?.setProperties(PropertyFactory.visibility(Property.NONE))
            return
        }
        val source = style.getSourceAs<ImageSource>(layer.id)
        if (source == null) {
            style.addSource(ImageSource(layer.id, quad(window), picture))
            val above = Layer.entries.drop(layer.ordinal + 1).firstOrNull { style.getLayer(it.id) != null }?.id ?: BaseMap.ROADS
            style.addLayerBelow(RasterLayer(layer.id, layer.id).apply { setProperties(*look(layer, state)) }, above)
        } else {
            if (windows[layer] != window) source.setCoordinates(quad(window))
            source.setImage(picture)
            style.getLayer(layer.id)?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
        }
        windows[layer] = window
    }

    private fun quad(w: MapWindow) = LatLngQuad(LatLng(w.north, w.west), LatLng(w.north, w.east), LatLng(w.south, w.east), LatLng(w.south, w.west))

    private companion object { const val PATIENCE = 200L }
}
