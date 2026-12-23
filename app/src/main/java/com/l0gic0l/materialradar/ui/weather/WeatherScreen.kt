@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.data.CardId
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.ModelRuns
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Status
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.adaptive.HingeSplit
import com.l0gic0l.materialradar.ui.adaptive.LocalRoom
import com.l0gic0l.materialradar.ui.adaptive.Room
import com.l0gic0l.materialradar.ui.adaptive.currentFold
import com.l0gic0l.materialradar.ui.components.barRoom
import com.l0gic0l.materialradar.ui.effects.PageBackdrop
import com.l0gic0l.materialradar.ui.effects.rememberParticleState
import com.l0gic0l.materialradar.ui.expressive.arriving
import com.l0gic0l.materialradar.ui.expressive.overMargin
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import java.time.Instant
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private val MARGIN = 16.dp

/**
 * The weather, a page for each place, side by side. [visible] is false while something else covers it. [beside] says
 * that the radar stands next to it, so that it needs none of its own. [onSky] tells whether the status bar lies on
 * the sky, which asks for white letters.
 */
@Composable
fun WeatherScreen(app: AppModel, visible: Boolean, beside: Boolean, modifier: Modifier = Modifier, onSky: (Boolean) -> Unit = {}, onRadar: (Place) -> Unit, onSearch: () -> Unit, onLocate: () -> Unit) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val reports by app.weather.reports.collectAsStateWithLifecycle()
    val status by app.weather.status.collectAsStateWithLifecycle()
    val now = rememberNow(app.clock)
    val pages = state.pages
    if (pages.isEmpty()) {
        LaunchedEffect(Unit) { onSky(true) }
        Welcome(now, visible, app.locating, modifier, onLocate, onSearch)
        return
    }
    val chosen = pages.indexOfFirst { it.id == state.current?.id }.coerceAtLeast(0)
    val pager = rememberPagerState(chosen) { pages.size }
    // The other screens choose a place as well; and a place that is swiped to is the chosen one from then on.
    LaunchedEffect(pages.size, state.current?.id) { if (pager.settledPage != chosen) pager.animateScrollToPage(chosen) }
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage }.filterNotNull().drop(1).collect { i ->
            app.weather.state.value.let { s -> s.pages.getOrNull(i)?.let { if (it.id != s.current?.id) app.weather.select(it.id) } }
        }
    }

    val sparks = rememberParticleState()
    Box(modifier) {
        PageBackdrop(LocalPrefs.current.backdrop, sparks, Modifier.fillMaxSize())
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { pages.getOrNull(it)?.id ?: it }) { i ->
            val place = pages.getOrNull(i) ?: return@HorizontalPager
            val near = visible && (pager.currentPage == i || pager.targetPage == i)
            LaunchedEffect(place, near, state.prefs.model) { if (near) app.refresh(place) }
            Page(
                app, place, reports[place.id], status[place.id] ?: Status(), now, near, beside, pages.size, i, { away(i, pager.currentPage, pager.currentPageOffsetFraction) },
                onSky = { if (pager.currentPage == i) onSky(it) }, onRadar = { onRadar(place) },
            )
        }
    }
}

@Composable
private fun Page(
    app: AppModel, place: Place, report: Report?, status: Status, now: Instant, active: Boolean, beside: Boolean, pages: Int, index: Int, slide: () -> Float, onSky: (Boolean) -> Unit, onRadar: () -> Unit,
) {
    val room = LocalRoom.current
    val f = report?.forecast
    val scope = rememberCoroutineScope()
    var pulled by remember { mutableStateOf(false) }
    val pull = rememberPullToRefreshState()
    val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    PullToRefreshBox(
        isRefreshing = pulled, onRefresh = { pulled = true; scope.launch { app.refresh(place, force = true).join(); pulled = false } }, state = pull,
        indicator = { PullToRefreshDefaults.LoadingIndicator(pull, pulled, Modifier.align(Alignment.TopCenter).padding(top = top)) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth >= 600.dp) 2 else 1
            if (room == Room.TABLETOP) {
                val grid = rememberLazyStaggeredGridState()
                LaunchedEffect(active) { if (active) onSky(true) }
                HingeSplit(false, currentFold().hinge, first = { m ->
                    BoxWithConstraints(m.clipToBounds()) { Hero(place, f, status, now, maxHeight, Modifier.fillMaxSize(), top, true, active, pages, index, slide) }
                }, second = { m -> Cards(app, place, report, status, now, active, beside, columns, grid, m, null, onRadar) })
                return@BoxWithConstraints
            }
            // Where there is more than one column the sky is a card of its own, and the bar above it has the page's color.
            val full = room == Room.PHONE
            val high = if (maxHeight < 480.dp) 236.dp else (maxHeight * 0.46f).coerceIn(340.dp, 430.dp)
            val grid = rememberLazyStaggeredGridState()
            val covered by remember(grid) { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > (grid.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: Int.MAX_VALUE) * 0.72f } }
            LaunchedEffect(active, covered, full) { if (active) onSky(full && !covered) }
            Cards(app, place, report, status, now, active, beside, columns, grid, Modifier.fillMaxSize(), hero = {
                val shape = if (full) androidx.compose.ui.graphics.RectangleShape else corner(32.dp)
                Hero(
                    place, f, status, now, high, (if (full) Modifier.overMargin(MARGIN) else Modifier.padding(top = top + 8.dp)).clip(shape), if (full) top else 0.dp, full, active, pages, index, slide,
                    gone = { if (grid.firstVisibleItemIndex == 0) grid.firstVisibleItemScrollOffset.toFloat() else 0f },
                )
            }, onRadar)
            AnimatedVisibility(covered && f != null, Modifier.align(Alignment.TopCenter), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) { SmallBar(place, f!!, now) }
        }
    }
}

/** What is left of the hero once it is scrolled away. */
@Composable
private fun SmallBar(place: Place, f: Forecast, now: Instant) {
    val at = remember(f, now.epochSecond / 60) { f.nowAt(now) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
        Row(Modifier.statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(place.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            WeatherIcon(at.code, at.day, size = 30.dp, moving = false)
            Text(LocalUnits.current.temp(at.temp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

/** The cards that take the whole width where there are two columns: the hourly one, and one that would stand alone above it. */
internal fun wideCards(cards: List<CardId>): Set<CardId> {
    val hourly = cards.indexOf(CardId.HOURLY)
    return if (hourly % 2 == 1) setOf(CardId.HOURLY, cards[hourly - 1]) else setOf(CardId.HOURLY)
}

@Composable
private fun Cards(
    app: AppModel, place: Place, report: Report?, status: Status, now: Instant, active: Boolean, beside: Boolean, columns: Int, grid: LazyStaggeredGridState, modifier: Modifier, hero: (@Composable () -> Unit)?, onRadar: () -> Unit,
) {
    val prefs = LocalPrefs.current
    val f = report?.forecast
    val models: suspend () -> ModelRuns = remember(place.at) { { app.weather.models(place) } }
    val alerts = report?.alerts.orEmpty().filter { it.activeAt(now) }
    val units = LocalUnits.current
    val rain = remember(f, now, units) { f != null && Words.rainAhead(f, now, units) != null }
    val cards = if (f == null) emptyList() else prefs.shownCards.filter { when (it) { CardId.RAIN -> rain; CardId.RADAR -> !beside; CardId.AIR -> report.air != null; else -> true } }
    val wide = wideCards(cards)
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(columns), modifier.testTag("cards"), grid, PaddingValues(MARGIN, if (hero == null) MARGIN else 0.dp, MARGIN, barRoom + 20.dp),
        verticalItemSpacing = 12.dp, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hero != null) item("hero", span = StaggeredGridItemSpan.FullLine) { hero() }
        if (f == null && status.problem != null && !status.loading) item("again", span = StaggeredGridItemSpan.FullLine) {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) { Button({ app.refresh(place, force = true) }) { Text("Try again") } }
        }
        if (alerts.isNotEmpty()) item("alerts", span = StaggeredGridItemSpan.FullLine) { AlertCards(alerts, now, f?.zoneId ?: app.zone, Modifier.arriving(0)) }
        cards.forEachIndexed { i, id ->
            item(id.name, id.name, if (id in wide) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane) {
                Card(app, id, place, f!!, report, now, active, prefs, models, Modifier.arriving(i + 1), onRadar)
            }
        }
        if (f != null) item("foot", span = StaggeredGridItemSpan.FullLine) { Foot(f, report, place.at, now) }
    }
}

@Composable
private fun Card(
    app: AppModel, id: CardId, place: Place, f: Forecast, report: Report, now: Instant, active: Boolean, prefs: UiPrefs, models: suspend () -> ModelRuns, modifier: Modifier, onRadar: () -> Unit,
) {
    when (id) {
        CardId.RAIN -> RainCard(f, now, modifier)
        CardId.HOURLY -> HourlyCard(f, now, prefs.hours, prefs.metric, { m -> app.prefs { copy(metric = m) } }, modifier)
        CardId.DAILY -> DailyCard(f, now, prefs.days, modifier)
        CardId.RADAR -> RadarCard(place, f.zoneId, app::smallRadar, active, modifier, onRadar)
        CardId.DETAILS -> DetailTiles(f, now, 2, modifier)
        CardId.AIR -> report.air?.let { air -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { AirCard(air, place.country); if (air.pollen.isNotEmpty()) PollenCard(air) } }
        CardId.SUN -> SunCard(place.at, f.zoneId, now, modifier)
        CardId.ACTIVITIES -> ActivitiesCard(f, now, modifier)
        CardId.MODELS -> ModelsCard(f, now, models, modifier)
    }
}

/** How old it all is, and who made it. */
@Composable
private fun Foot(f: Forecast, report: Report, at: LatLon, now: Instant) {
    val links = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Words.age(Instant.ofEpochSecond(f.fetchedAt), now), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        val alerts = if (Nws.covers(at) && report.alertsAt > 0) ", warnings by the National Weather Service" else ""
        Text("Forecast by Open-Meteo.com$alerts", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
        androidx.compose.material3.TextButton({ links.openUri("https://open-meteo.com/") }) { Text("About the data") }
    }
}

/** The very first page: a sky, and the two ways to a forecast. */
@Composable
private fun Welcome(now: Instant, visible: Boolean, locating: Boolean, modifier: Modifier, onLocate: () -> Unit, onSearch: () -> Unit) {
    // Nobody knows where this is yet; the clock is enough for day and night. The sun or the moon stands high, clear of the words.
    val day = now.atZone(java.time.ZoneId.systemDefault()).hour in 6..17
    Box(modifier) {
        SkyScene(SkyState(Condition(Sky.CLEAR), 0, if (day) 65.0 else -20.0, 0.5f, SunMoon.moonPhase(now).toFloat(), false, 4f), Modifier.fillMaxSize(), visible)
        Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 28.dp, vertical = 24.dp).widthIn(max = 460.dp).padding(bottom = 60.dp)) {
            Text("Where should the weather be?", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.semantics { heading() })
            Text("Forecast, rain and warnings for as many places as you like, and a radar for all of them.", style = MaterialTheme.typography.bodyLarge, color = Color.White, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
            Button(onLocate, Modifier.fillMaxWidth().heightIn(min = 60.dp), enabled = !locating, contentPadding = ButtonDefaults.ContentPadding) {
                if (locating) LoadingIndicator(Modifier.heightIn(max = 32.dp)) else Icon(Icons.Rounded.MyLocation, null)
                Text(if (locating) "Looking for you" else "Use my location", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
            FilledTonalButton(onSearch, Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = 60.dp)) {
                Icon(Icons.Rounded.Search, null)
                Text("Search for a place", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
