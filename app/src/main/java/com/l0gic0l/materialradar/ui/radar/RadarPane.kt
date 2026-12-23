@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.radar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.WindLayer
import com.l0gic0l.materialradar.radar.Legend
import com.l0gic0l.materialradar.radar.LoopState
import com.l0gic0l.materialradar.radar.Mode
import com.l0gic0l.materialradar.radar.OverlayState
import com.l0gic0l.materialradar.radar.RadarModel
import com.l0gic0l.materialradar.radar.Telling
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.adaptive.HingeSplit
import com.l0gic0l.materialradar.ui.adaptive.LocalRoom
import com.l0gic0l.materialradar.ui.adaptive.Room
import com.l0gic0l.materialradar.ui.adaptive.currentFold
import com.l0gic0l.materialradar.ui.expressive.rememberMorphingShape
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The panels that can be opened over the map. */
internal enum class Panel { LAYERS, STATIONS, PAST, TAPPED }

/**
 * The radar: the map, and on it the time, the tools and the panels. While it is not [visible] it stays as it is
 * and does no work. Half folded like a laptop, the map stands above the hinge and everything to touch lies below;
 * half folded like a book, the map keeps to the right of the hinge, and with [desk] the tools lie to the left of it.
 * [framed] makes the map a card that keeps clear of the status bar. Where the pane grows and shrinks, the map behind it
 * is always [steady] wide, and the pane shows its middle: a map that changes its size is a stretched picture of itself
 * until it is drawn anew, and has to load the radar for its new size. [onShare] gets how many pixels of the map's width
 * can be seen, or null if that is all of it.
 */
@Composable
fun RadarPane(
    app: AppModel, visible: Boolean, modifier: Modifier = Modifier, desk: Boolean = true, framed: Boolean = false, steady: Dp? = null,
    onForecast: (Place) -> Unit = {}, onLocate: () -> Unit = {}, onCredits: () -> Unit = {}, onShare: ((seen: Int?) -> Unit)? = null,
) {
    val model = app.radar
    val prefs = LocalPrefs.current
    val units = LocalUnits.current
    val tones = radarTones()
    val colors = mapColors(prefs.radar.map)
    LaunchedEffect(prefs.radar, units, tones, colors) { model.setup(RadarModel.Setup(prefs.radar, units, app.zone, tones, colors)) }
    LifecycleStartEffect(visible) {
        model.show(visible)
        onStopOrDispose { model.show(false) }
    }

    val state by model.engine.state.collectAsStateWithLifecycle()
    val overlays by model.feed.state.collectAsStateWithLifecycle()
    val data by app.weather.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<Panel?>(null) }
    val panel = if (model.tapped != null) Panel.TAPPED else open
    fun toggle(p: Panel) { model.dismiss(); open = if (panel == p) null else p }
    fun close() { if (model.tapped != null) model.dismiss() else open = null }
    // Whoever touches the map wants to see that, not the panel that was open before.
    LaunchedEffect(model.tapped != null) { if (model.tapped != null) open = null }
    BackHandler(visible && panel != null) { close() }

    val host = LocalMapHost.current
    val map = remember(host) { movableContentOf { m: Modifier, on: Boolean -> if (host != null) host.Map(model.map, on, m) else Box(m) } }
    fun controls(seen: Int?) = Controls(app, state, overlays, data.current, panel, ::toggle, ::close, onForecast, onLocate, onCredits, onShare?.let { { it(seen) } })
    val controls = controls(null)
    // Whether the timeline and the tools lie on the map or [beside] it, the map has the same place in here: one that is
    // moved to another is taken off the screen for a moment, and shows nothing until it has drawn everything again.
    val pane: @Composable (Modifier, Boolean) -> Unit = { m, beside ->
        BoxWithConstraints(m.testTag("pane")) {
            // It keeps its scale where everything else is drawn smaller.
            val real = Density(LocalContext.current)
            CompositionLocalProvider(LocalDensity provides real) {
                Box(Modifier.steady(steady).fillMaxSize()) {
                    map(Modifier.fillMaxSize(), visible)
                    Wind(app, overlays, visible)
                }
            }
            if (beside) {
                MapFurniture(controls, bottom = 0.dp, tall = null)
                Credit(controls, Modifier.align(Alignment.BottomStart).padding(2.dp))
            } else {
                Over(controls(constraints.maxWidth), maxWidth, maxHeight)
                KeepInView(model, panel, constraints.maxWidth / real.density, constraints.maxHeight / real.density)
            }
        }
    }
    val card = if (framed) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom)).padding(top = 8.dp, end = 12.dp, bottom = 12.dp).clip(corner(28.dp)) else Modifier
    val ground = MaterialTheme.colorScheme.background
    when (LocalRoom.current) {
        Room.TABLETOP -> HingeSplit(false, currentFold().hinge, modifier.background(ground), first = { m -> pane(m, true) }, second = { m -> Desk(controls, m) })
        Room.BOOK -> HingeSplit(true, currentFold().hinge, modifier, first = { m ->
            // The box is there without the desk too, or the map would take its half.
            Box(m) { AnimatedVisibility(desk, enter = fadeIn() + slideInHorizontally { -it / 3 }, exit = fadeOut() + slideOutHorizontally { -it / 3 }) { SideDesk(controls, Modifier.fillMaxSize().background(ground)) } }
        }, second = { m -> pane(m.then(card), desk) })
        else -> pane(modifier.then(card), false)
    }
}

/** Something that is [width] wide whatever room there is, and stays in the middle of it. */
private fun Modifier.steady(width: Dp?): Modifier = if (width == null) this else layout { it, room ->
    val placed = it.measure(Constraints.fixed(width.roundToPx().coerceAtLeast(room.maxWidth), room.maxHeight))
    layout(room.maxWidth, room.maxHeight) { placed.place((room.maxWidth - placed.width) / 2, 0) }
}

/** What the pieces over the map need to know, in one place. */
private class Controls(
    val app: AppModel, val state: LoopState, val overlays: OverlayState, val place: Place?, val panel: Panel?,
    val toggle: (Panel) -> Unit, val close: () -> Unit, val onForecast: (Place) -> Unit, val onLocate: () -> Unit, val onCredits: () -> Unit, val onShare: (() -> Unit)?,
) {
    val model get() = app.radar
}

@Composable
private fun Wind(app: AppModel, overlays: OverlayState, visible: Boolean) {
    val field = overlays.wind ?: return
    if (!visible || Overlay.WIND !in LocalPrefs.current.radar.overlays) return
    val colors = mapColors(LocalPrefs.current.radar.map)
    WindLayer(field, app.radar.map, if (colors.dark) Color.White else Color(0xFF1B2B3A), decorativeMotion(), Modifier.testTag("wind").fillMaxSize())
}

/** The usual arrangement: the timeline along the bottom, and panels from below, or beside the map when it is wide. */
@Composable
private fun Over(c: Controls, width: Dp, height: Dp) {
    val side = width >= 640.dp
    val low = height < 480.dp
    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    Box(Modifier.fillMaxSize()) {
        MapFurniture(c, bottom = if (low) 0.dp else 190.dp, tall = !low)
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(end = if (side && c.panel != null) 372.dp else 0.dp).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).widthIn(max = 620.dp),
        ) {
            Credit(c, Modifier)
            MapCard { TimelineCard(c, Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)) }
        }
        AnimatedContent(
            c.panel,
            transitionSpec = {
                val come = if (side) slideInHorizontally(slide) { it } else slideInVertically(slide) { it }
                val go = if (side) slideOutHorizontally(slide) { it } else slideOutVertically(slide) { it }
                (come + fadeIn()) togetherWith (go + fadeOut()) using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.BottomEnd, modifier = Modifier.align(Alignment.BottomEnd), label = "panel",
        ) { p ->
            if (p != null) PanelOf(
                p, c, side,
                if (side) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 12.dp, bottom = 12.dp, end = 12.dp).width(360.dp).heightIn(max = height)
                else Modifier.fillMaxWidth().widthIn(max = 640.dp).heightIn(max = if (low) height * 0.92f else height * 0.6f),
            )
        }
    }
}

/** The lower half when the phone stands like a laptop: the timeline beside whatever panel is open. */
@Composable
private fun Desk(c: Controls, modifier: Modifier) {
    Row(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MapCard { TimelineCard(c, Modifier.padding(16.dp)) }
            Tools(c, tall = false, open = c.panel ?: Panel.LAYERS)
        }
        PanelOf(c.panel ?: Panel.LAYERS, c, true, Modifier.weight(1f).fillMaxHeight(), closes = c.panel != null)
    }
}

/** The left half when the phone is held like a book: the same things below each other. */
@Composable
private fun SideDesk(c: Controls, modifier: Modifier) {
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MapCard { TimelineCard(c, Modifier.padding(16.dp)) }
        Tools(c, tall = false, open = c.panel ?: Panel.LAYERS)
        PanelOf(c.panel ?: Panel.LAYERS, c, true, Modifier.fillMaxWidth().weight(1f), closes = c.panel != null)
    }
}

@Composable
private fun TimelineCard(c: Controls, modifier: Modifier) {
    val prefs = LocalPrefs.current.radar
    val units = LocalUnits.current
    val tones = radarTones()
    val now = rememberNow(c.app.clock)
    val engine = c.model.engine
    val strip = remember(c.state.edition, c.place) { c.place?.let { engine.along(it.at) }.orEmpty() }
    val at = engine.at.collectAsStateWithLifecycle()
    Column(modifier) {
        Timeline(c.state, at::value, strip, now, c.app.zone, { if (c.state.playing) engine.pause() else engine.play() }, engine::seek, engine::scrub, engine::release)
        if (prefs.legend) LegendRow(remember(c.state.scale, prefs.colors, tones, units) { Legend.of(c.state.scale, prefs.colors, tones, units) }, Modifier.padding(top = 6.dp))
    }
}

/** The chips along the top, and the tools at the side unless they are somewhere else, where [tall] is null. */
@Composable
private fun MapFurniture(c: Controls, bottom: Dp, tall: Boolean?) {
    Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { Chips(c) }
        AnimatedVisibility(tall != null && c.panel == null, enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f), modifier = Modifier.padding(start = 8.dp, bottom = bottom)) {
            Tools(c, tall == true)
        }
    }
}

@Composable
private fun Chips(c: Controls) {
    val scheme = MaterialTheme.colorScheme
    val units = LocalUnits.current
    val model = c.model
    c.place?.let { p ->
        // Read again for every picture of the loop.
        val reading = remember(c.state.edition, c.state.index, p) { model.engine.read(p.at) }
        val color = remember(c.state.edition, c.state.index, p) { model.engine.along(p.at).getOrElse(c.state.index) { 0 } }
        MapChip(p.name, dot = if (color == 0) scheme.outlineVariant else Color(color), note = reading?.let { Telling.of(it, units).first } ?: if (model.engine.covers(p.at)) "Dry" else Telling.silence(c.state), onClick = { model.go(p) })
    }
    val mode = c.state.mode
    val close: @Composable () -> Unit = { IconButton(model::live) { Icon(Icons.Rounded.Close, "Back to now, all radars") } }
    if (mode is Mode.Site) model.site?.let { MapChip("${it.id} ${it.name}", Icons.Rounded.SettingsInputAntenna, strong = true, note = if (mode.velocity) "Wind along the beam" else "One station", onClick = { c.toggle(Panel.STATIONS) }, trailing = close) }
    if (mode is Mode.Past) MapChip(model.storm?.title ?: "From the archive", Icons.Rounded.History, strong = true, note = PAST.format(mode.from.atZone(c.app.zone)), onClick = { c.toggle(Panel.PAST) }, trailing = close)
    c.state.problem?.let { MapChip(it.label, Icons.Rounded.CloudOff, onClick = {}) }
    if (c.overlays.failed.isNotEmpty() && c.state.problem == null) MapChip(c.overlays.failed.joinToString { it.label }, Icons.Rounded.CloudOff, note = "Not available right now", onClick = { c.toggle(Panel.LAYERS) })
    if (c.state.loading && c.state.loaded.isEmpty()) LoadingIndicator(Modifier.size(44.dp))
}

private val PAST = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)

@Composable
private fun Tools(c: Controls, tall: Boolean, open: Panel? = c.panel) {
    val model = c.model
    val turned by remember { derivedStateOf { kotlin.math.abs(model.map.eye.bearing) > 1 } }
    val tools: @Composable () -> Unit = {
        Tool(Icons.Rounded.Layers, "Layers", open == Panel.LAYERS) { c.toggle(Panel.LAYERS) }
        if (c.app.locating) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) } else Tool(Icons.Rounded.MyLocation, "Where I am", false, c.onLocate)
        Tool(Icons.Rounded.SettingsInputAntenna, "Radar stations", open == Panel.STATIONS || c.state.mode is Mode.Site) { c.toggle(Panel.STATIONS) }
        Tool(Icons.Rounded.History, "Past storms", open == Panel.PAST || c.state.mode is Mode.Past) { c.toggle(Panel.PAST) }
        if (c.onShare != null) Tool(Icons.Rounded.Share, "Share this picture", false, c.onShare)
        if (turned) Tool(Icons.Rounded.Navigation, "Turn north up", true) { model.map.north() }
    }
    Surface(shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f), contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 4.dp) {
        if (tall) Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { tools() } else Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) { tools() }
    }
}

/** A round button that turns into a cookie while what it opens is open. */
@Composable
private fun Tool(icon: ImageVector, name: String, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = rememberMorphingShape(if (active) MaterialShapes.Cookie9Sided else MaterialShapes.Circle)
    IconButton(onClick, Modifier.size(48.dp).background(if (active) scheme.primary else Color.Transparent, shape).semantics { stateDescription = if (active) "On" else "" }) {
        Icon(icon, name, tint = if (active) scheme.onPrimary else scheme.onSurface)
    }
}

/** Whose map and whose radar it is. It has to be readable on the map itself. */
@Composable
private fun Credit(c: Controls, modifier: Modifier) {
    val text = (listOf(BaseMap.credit(LocalPrefs.current.radar.map)) + c.state.credits).joinToString(" · ")
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 10.dp, bottom = 6.dp, end = 10.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), CircleShape).clickable(onClickLabel = "About the sources", onClick = c.onCredits).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun PanelOf(p: Panel, c: Controls, side: Boolean, modifier: Modifier, closes: Boolean = true) {
    val app = c.app
    val model = c.model
    val prefs = LocalPrefs.current.radar
    val now = rememberNow(app.clock)
    val units = LocalUnits.current
    // The last one stays readable while the panel leaves.
    val tapped = remember { mutableStateOf(model.tapped) }.also { t -> model.tapped?.let { t.value = it } }.value
    val title = when (p) { Panel.LAYERS -> "Layers"; Panel.STATIONS -> "Radar stations"; Panel.PAST -> "Past storms"; Panel.TAPPED -> tapped?.name?.name ?: tapped?.at?.label().orEmpty() }
    val subtitle = if (p == Panel.TAPPED && tapped != null) listOfNotNull(tapped.name?.region?.takeIf { it.isNotEmpty() }, c.place?.let { from(it, tapped.at, units) }).joinToString(", ").ifEmpty { null } else null
    PanelFrame(title, subtitle, side, if (closes) c.close else null, modifier) {
        when (p) {
            Panel.LAYERS -> LayersContent(prefs, app::radarPrefs)
            Panel.STATIONS -> StationsContent(
                model.site?.at ?: model.map.eye.center, model.site, (c.state.mode as? Mode.Site)?.velocity == true, Overlay.SITES in prefs.overlays,
                onPick = { model.look(it) }, onVelocity = model::velocity, onLeave = { model.live(); c.close() },
                onShowSites = { on -> app.radarPrefs { copy(overlays = if (on) overlays + Overlay.SITES else overlays - Overlay.SITES) } },
            )
            Panel.PAST -> PastContent(now, app.zone, onPick = { model.replay(it); c.close() }, onStorm = { model.replay(it); c.close() })
            Panel.TAPPED -> if (tapped != null) {
                val data by app.weather.state.collectAsStateWithLifecycle()
                val saved = data.places.any { it.id == tapped.name?.id }
                val strip = remember(c.state.edition, tapped.at) { model.engine.along(tapped.at) }
                val reading = remember(c.state.edition, c.state.index, tapped.at) { model.engine.read(tapped.at) }
                TapContent(
                    tapped, reading, model.engine.covers(tapped.at), strip, c.state, now, saved, model::read,
                    onSave = { tapped.name?.let { app.weather.addPlace(it); app.say("${it.name} saved") } },
                    onOpen = { tapped.name?.let { p -> model.dismiss(); c.onForecast(p) } },
                    onStation = { model.look(it) },
                )
            }
        }
    }
}

private fun from(place: Place, at: LatLon, units: com.l0gic0l.materialradar.core.Units): String? {
    val d = place.at.distanceTo(at)
    return if (d < 2000) null else "${units.distance(d)} ${compass(place.at.bearingTo(at))} of ${place.name}"
}

/** Moves the map when the panel would cover the point that was touched. [w] by [h] of the map can be seen, around its middle. */
@Composable
private fun KeepInView(model: RadarModel, panel: Panel?, w: Float, h: Float) {
    val at = model.tapped?.at
    LaunchedEffect(at) {
        if (at == null || panel != Panel.TAPPED) return@LaunchedEffect
        val p = FloatArray(2)
        val eye = model.map.eye
        eye.toScreen(at, w, h, p)
        if (w >= 640) { if (p[0] > w - 400) model.map.go(eye.fromScreen(w / 2 + (p[0] - (w - 372) / 2), p[1], w, h)) }
        else if (p[1] > h * 0.34f) model.map.go(eye.fromScreen(w / 2, h / 2 + (p[1] - h * 0.22f), w, h))
    }
}
