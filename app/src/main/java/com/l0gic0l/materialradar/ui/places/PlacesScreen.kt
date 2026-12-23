@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.places

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Status
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.components.PageColumn
import com.l0gic0l.materialradar.ui.components.PageScaffold
import com.l0gic0l.materialradar.ui.components.SearchBar
import com.l0gic0l.materialradar.ui.components.SearchPill
import com.l0gic0l.materialradar.ui.components.barRoom
import com.l0gic0l.materialradar.ui.components.pagePadding
import com.l0gic0l.materialradar.ui.expressive.Badge
import com.l0gic0l.materialradar.ui.expressive.ReorderList
import com.l0gic0l.materialradar.ui.expressive.ShapeBadge
import com.l0gic0l.materialradar.ui.expressive.arriving
import com.l0gic0l.materialradar.ui.expressive.pressedStackShape
import com.l0gic0l.materialradar.ui.motion.pressScale
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.tell
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import com.l0gic0l.materialradar.ui.weather.SkyState
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import com.l0gic0l.materialradar.ui.weather.skyLook
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The saved places under their own skies, and the search for more. [onOpen] shows the weather of one. */
@Composable
fun PlacesScreen(app: AppModel, visible: Boolean, searching: Boolean, onSearching: (Boolean) -> Unit, messages: SnackbarHostState, onOpen: (Place) -> Unit, onLocate: () -> Unit) {
    BackHandler(visible && searching) { onSearching(false) }
    AnimatedContent(searching, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "places") { search ->
        if (search) Search(app, onClose = { onSearching(false) }, onLocate) { onSearching(false); onOpen(it) }
        else Saved(app, visible, messages, onSearch = { onSearching(true) }, onOpen, onLocate)
    }
}

@Composable
private fun Saved(app: AppModel, visible: Boolean, messages: SnackbarHostState, onSearch: () -> Unit, onOpen: (Place) -> Unit, onLocate: () -> Unit) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val reports by app.weather.reports.collectAsStateWithLifecycle()
    val status by app.weather.status.collectAsStateWithLifecycle()
    val now = rememberNow(app.clock)
    var editing by rememberSaveable { mutableStateOf(false) }
    val edits = editing && state.pages.isNotEmpty()
    LaunchedEffect(visible) { if (visible) app.refresh() }
    BackHandler(visible && edits) { editing = false }
    PageScaffold(
        "Places", onBack = null,
        actions = {
            if (state.pages.isNotEmpty()) TextButton({ editing = !edits }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(end = 8.dp)) {
                Icon(if (edits) Icons.Rounded.Check else Icons.Rounded.Edit, null, Modifier.size(ButtonDefaults.IconSize))
                Text(if (edits) "Done" else "Edit", Modifier.padding(start = 8.dp))
            }
        },
    ) { m ->
        AnimatedContent(edits, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "edit") { edit ->
            if (edit) Editor(app, state.here, state.places, state.current?.id, messages, m)
            else LazyVerticalGrid(
                GridCells.Adaptive(264.dp), m.fillMaxSize().testTag("places"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = barRoom + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("search", { GridItemSpan(maxLineSpan) }) { SearchPill("City or ZIP code", onSearch, Modifier.fillMaxWidth()) }
                if (state.here == null) item("locate", { GridItemSpan(maxLineSpan) }) { LocateRow(app.locating, onLocate) }
                items(state.pages, { it.id }) { p ->
                    PlaceCard(p, reports[p.id], status[p.id] ?: Status(), now, app.zone, p.id == state.current?.id, Modifier.animateItem().arriving(state.pages.indexOf(p))) { onOpen(p) }
                }
            }
        }
    }
}

/** A place under its own sky: what it is like there now, and what time it is. */
@Composable
private fun PlaceCard(place: Place, report: Report?, status: Status, now: Instant, home: java.time.ZoneId, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val f = report?.forecast
    val interaction = remember { MutableInteractionSource() }
    val shape = corner(28.dp)
    val at = remember(f, now.epochSecond / 60) { f?.nowAt(now) }
    val sky = if (f == null || at == null) null else skyLook(remember(f, now.epochSecond / 60) { SkyState.of(at, place.at, f.zoneId, now) })
    val ground = if (sky == null) Modifier.background(scheme.surfaceContainer) else Modifier.background(Brush.verticalGradient(listOf(sky.top, sky.middle, sky.low)))
    val ink = if (sky == null) scheme.onSurface else Color.White
    Surface(
        onClick, modifier.pressScale(interaction, 0.97f).fillMaxWidth().then(if (chosen) Modifier.border(3.dp, scheme.primary, shape).padding(5.dp) else Modifier),
        shape = if (chosen) corner(24.dp) else shape, color = Color.Transparent, contentColor = ink, interactionSource = interaction,
    ) {
        Row(Modifier.then(ground).heightIn(min = 116.dp).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (place.isHere) Icon(Icons.Rounded.NearMe, "Where you are", Modifier.padding(end = 6.dp).size(18.dp))
                    Text(place.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(listOfNotNull(place.region.takeIf { it.isNotEmpty() }, f?.let { clock(now.atZone(it.zoneId), now.atZone(home)) }).joinToString(", "), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (at != null) Text(Condition.of(at.code).label(at.day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                val worst = report?.alerts.orEmpty().filter { it.activeAt(now) }
                if (worst.isNotEmpty()) Warned(worst)
            }
            if (f != null && at != null) Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The sky is never bright, so the symbols take the colors they have in the dark.
                    CompositionLocalProvider(LocalDark provides true) { WeatherIcon(at.code, at.day, Modifier.padding(end = 8.dp), 34.dp, moving = false, named = false) }
                    Text(LocalUnits.current.temp(at.temp), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Medium)
                }
                HighLow(f, now)
            } else if (status.loading) LoadingIndicator(Modifier.size(40.dp)) else status.problem?.let { Text(it.label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 130.dp)) }
        }
    }
}

@Composable
private fun HighLow(f: Forecast, now: Instant) {
    val today = f.daysFrom(now, 1).firstOrNull() ?: return
    val units = LocalUnits.current
    Text("${units.temp(today.high)} / ${units.temp(today.low)}", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Warned(alerts: List<Alert>) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.padding(top = 6.dp), corner(10.dp), scheme.errorContainer, scheme.onErrorContainer) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp))
            Text(alerts.first().event + if (alerts.size > 1) " and ${alerts.size - 1} more" else "", style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** The time there, with the day if it is another one than here. It is not torn apart where a line ends. */
@Composable
private fun clock(there: ZonedDateTime, here: ZonedDateTime): String {
    val time = LocalUnits.current.time(there)
    return (if (there.toLocalDate() == here.toLocalDate()) time else "${there.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)} $time").replace(' ', '\u00A0')
}

@Composable
private fun LocateRow(locating: Boolean, onLocate: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onLocate, enabled = !locating, shape = corner(24.dp), color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (locating) LoadingIndicator(Modifier.size(42.dp)) else ShapeBadge(Icons.Rounded.MyLocation, Badge.COOKIE, scheme.primaryContainer, scheme.onPrimaryContainer, size = 42.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(if (locating) "Looking for you" else "Use my location", style = MaterialTheme.typography.titleMedium)
                Text("Services get it rounded to about a kilometer", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** The same places as plain rows, to be put in order, renamed and removed. */
@Composable
private fun Editor(app: AppModel, here: Place?, places: List<Place>, chosen: String?, messages: SnackbarHostState, modifier: Modifier) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    fun remove(p: Place) {
        val index = places.indexOf(p)
        val was = p.id == chosen
        if (p.isHere) app.weather.forgetHere() else app.weather.removePlace(p.id)
        // Without any places there is no editor either, but there still has to be a way back.
        app.viewModelScope.launch {
            if (messages.tell("${p.name} removed", "Undo")) {
                if (p.isHere) { app.weather.setHere(p); if (was) app.weather.select(p.id) } else app.weather.putBack(p, index, was)
                app.refresh(p)
            }
        }
    }
    PageColumn(modifier) {
        if (here != null) Surface(Modifier.fillMaxWidth(), corner(24.dp), MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
                Remove(here, ::remove)
                Icon(Icons.Rounded.NearMe, null, Modifier.size(20.dp))
                Column(Modifier.padding(start = 10.dp, end = 16.dp)) {
                    Text(here.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Where you are", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ReorderList(places, { it.id }, { it.name }, { order -> app.weather.orderPlaces(order.map { it.id }) }) { p ->
            Remove(p, ::remove)
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.region.isNotEmpty()) Text(p.region, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ renaming = p.id }) { Icon(Icons.Rounded.Edit, "Rename ${p.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text("Drag the handles to change the order. The weather page and the widgets follow it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    }
    places.firstOrNull { it.id == renaming }?.let { p -> Rename(p, onClose = { renaming = null }) { app.weather.renamePlace(p.id, it); renaming = null } }
}

@Composable
private fun Remove(p: Place, onRemove: (Place) -> Unit) {
    IconButton({ onRemove(p) }, Modifier.padding(horizontal = 4.dp)) { Icon(Icons.Rounded.Close, "Remove ${p.name}", tint = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Rename(place: Place, onClose: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable(place.id) { mutableStateOf(place.name) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Rename ${place.name}") },
        text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton({ onDone(name.trim()) }, enabled = name.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Save") } },
        dismissButton = { TextButton(onClose, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

private sealed interface Found {
    data object Nothing : Found
    data object Looking : Found
    data class Some(val places: List<Place>) : Found
    data class Failed(val problem: Problem) : Found
}

/** The search: it looks a moment after the last letter. */
@Composable
private fun Search(app: AppModel, onClose: () -> Unit, onLocate: () -> Unit, onPick: (Place) -> Unit) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Found>(Found.Nothing) }
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(query, round) {
        if (query.trim().length < 2) { found = Found.Nothing; return@LaunchedEffect }
        delay(300)
        found = Found.Looking
        found = try {
            Found.Some(app.weather.search(query))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Found.Failed(Problem.of(e))
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { SearchBar(query, "City or ZIP code", { query = it }, onClose) },
    ) { padding ->
        Box(Modifier.pagePadding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when (val f = found) {
                Found.Nothing -> Column(Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    LocateRow(app.locating, onLocate)
                    Text("Coordinates work too, such as 40.44, -80.00", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                }
                Found.Looking -> LoadingIndicator(Modifier.padding(top = 56.dp).size(56.dp))
                is Found.Failed -> Note(f.problem.label) { TextButton({ round++ }, shapes = ButtonDefaults.shapes()) { Text("Try again") } }
                is Found.Some -> if (f.places.isEmpty()) Note("Nothing found for “${query.trim()}”") else Results(f.places, state.places.mapTo(mutableSetOf()) { it.id }, onPick)
            }
        }
    }
}

@Composable
private fun Note(text: String, more: @Composable () -> Unit = {}) {
    Column(Modifier.padding(top = 56.dp, start = 24.dp, end = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        more()
    }
}

@Composable
private fun Results(places: List<Place>, saved: Set<String>, onPick: (Place) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = barRoom + 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(places, { _, p -> p.id }) { i, p ->
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            Surface({ onPick(p) }, Modifier.animateItem().fillMaxWidth(), shape = pressedStackShape(i, places.size, pressed), color = scheme.surfaceContainer, interactionSource = interaction) {
                Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShapeBadge(Icons.Rounded.Place, Badge.COOKIE, scheme.primaryContainer, scheme.onPrimaryContainer, size = 42.dp, active = pressed)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (p.region.isNotEmpty()) Text(p.region, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(if (p.id in saved) Icons.Rounded.Check else Icons.Rounded.Add, if (p.id in saved) "Saved already" else null, tint = scheme.primary)
                }
            }
        }
    }
}
