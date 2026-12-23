package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Problem
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import kotlinx.coroutines.CancellationException

/** The places with the weather there now. A tap shows one, holding it moves or removes it. */
@Composable
internal fun PlacesPage(app: AppModel, ways: Ways, locate: () -> Unit, find: () -> Unit) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val reports by app.weather.reports.collectAsStateWithLifecycle()
    val now = rememberNow(app.clock)
    val units = LocalUnits.current
    LaunchedEffect(Unit) { app.refresh() }
    // Once the watch was found its weather is what one wants to see.
    val here = state.here
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(here != null) { if (here != null && waiting) ways.home() }
    ListPage {
        title("Places")
        items(state.pages, { it.id }) { p ->
            val s = shrinking()
            val at = reports[p.id]?.forecast?.nowAt(now)
            FilledTonalButton(
                { app.weather.select(p.id); ways.home() }, s.box, onLongClick = { ways.place(p) }, onLongClickLabel = "Move or remove", transformation = s.surface,
                icon = { if (at != null) WeatherIcon(at.code, at.day, size = 28.dp) },
                secondaryLabel = p.region.ifEmpty { if (p.isHere) "You are here" else null }?.let { {
                    if (p.isHere) Icon(Icons.Rounded.NearMe, "Your location", Modifier.padding(end = 4.dp).size(12.dp).align(Alignment.CenterVertically))
                    Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } },
            ) {
                Fitting(p.name, Modifier.weight(1f))
                if (at != null) Text(units.temp(at.temp), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
        button("Add a place", icon = Icons.Rounded.Add, colors = { ButtonDefaults.buttonColors() }, onClick = find)
        if (here == null) button(if (app.locating) "Looking for you" else "Use my location", icon = Icons.Rounded.NearMe, key = "here", enabled = !app.locating) { waiting = true; locate() }
        if (state.pages.isNotEmpty()) note("Hold a place to move or remove it")
    }
}

/** What can be done with a place. */
@Composable
internal fun PlacePage(app: AppModel, id: String?, ways: Ways) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val place = state.pages.firstOrNull { it.id == id }
    ListPage {
        title(place?.name ?: "Place")
        if (place == null) return@ListPage
        val at = state.places.indexOfFirst { it.id == id }
        if (at > 0) button("Move up", icon = Icons.Rounded.ArrowUpward) { app.weather.orderPlaces(state.places.map { it.id }.toMutableList().apply { add(at - 1, removeAt(at)) }) }
        button("Remove", icon = Icons.Rounded.Delete) {
            ways.back()
            if (place.isHere) app.weather.forgetHere() else app.weather.removePlace(place.id)
        }
        if (at == 0 && !place.isHere) note("Tiles and complications show the first place" + if (state.here != null) " after your location" else "")
    }
}

private sealed interface Found {
    data object Looking : Found
    data class Places(val list: List<Place>) : Found
    data class Failed(val why: Problem) : Found
}

/** The places called [name]. */
@Composable
internal fun SearchPage(app: AppModel, name: String, ways: Ways, find: () -> Unit) {
    var turn by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<Found>(Found.Looking) }
    LaunchedEffect(name, turn) {
        found = Found.Looking
        found = try { Found.Places(app.weather.search(name)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Found.Failed(Problem.of(e)) }
    }
    ListPage {
        title(name)
        when (val now = found) {
            Found.Looking -> item("looking") { Row(shrinking().plain, verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(28.dp)) } }
            is Found.Failed -> { note(now.why.label); button("Try again", icon = Icons.Rounded.Refresh) { turn++ } }
            is Found.Places -> {
                if (now.list.isEmpty()) note("There is no place of that name")
                for (p in now.list) button(p.name, listOf(p.region, p.country.takeIf { it != "US" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(", "), key = p.id) { app.weather.addPlace(p); ways.home() }
                button("Another name", icon = Icons.Rounded.Search, onClick = find)
            }
        }
    }
}
