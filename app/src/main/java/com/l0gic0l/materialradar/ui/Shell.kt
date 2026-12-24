@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigationevent.NavigationEvent
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.ScreenLock
import com.l0gic0l.materialradar.data.ScreenTransition
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.map.LocalMapHost
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.adaptive.LocalFold
import com.l0gic0l.materialradar.ui.adaptive.LocalRoom
import com.l0gic0l.materialradar.ui.adaptive.LocalScreenSettled
import com.l0gic0l.materialradar.ui.adaptive.Room
import com.l0gic0l.materialradar.ui.adaptive.rememberFold
import com.l0gic0l.materialradar.ui.adaptive.roomFor
import com.l0gic0l.materialradar.ui.adaptive.splitAt
import com.l0gic0l.materialradar.ui.components.LocalReachesBottom
import com.l0gic0l.materialradar.ui.motion.AnimationSpeed
import com.l0gic0l.materialradar.ui.motion.BackGestureState
import com.l0gic0l.materialradar.ui.motion.ScreenMotion
import com.l0gic0l.materialradar.ui.motion.notesTouch
import com.l0gic0l.materialradar.ui.motion.predictiveBack
import com.l0gic0l.materialradar.ui.motion.rememberBackGesture
import com.l0gic0l.materialradar.ui.motion.rememberScreenMotion
import com.l0gic0l.materialradar.ui.motion.roundedWhileMoving
import com.l0gic0l.materialradar.ui.places.PlacesScreen
import com.l0gic0l.materialradar.ui.radar.RadarPane
import com.l0gic0l.materialradar.ui.radar.mapColors
import com.l0gic0l.materialradar.ui.radar.rememberShare
import com.l0gic0l.materialradar.ui.settings.SettingsPageScreen
import com.l0gic0l.materialradar.ui.settings.SettingsScreen
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.ui.weather.WeatherScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The four places in the app. The radar has no page: it is one map that lies over the pages or beside them. */
internal enum class Spot(val label: String, val icon: ImageVector, val chosen: ImageVector, val route: String?) {
    WEATHER("Weather", Icons.Outlined.WbSunny, Icons.Rounded.WbSunny, "weather"),
    RADAR("Radar", Icons.Outlined.Radar, Icons.Rounded.Radar, null),
    PLACES("Places", Icons.Outlined.Place, Icons.Rounded.Place, "places"),
    SETTINGS("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings, "settings"),
}

/** What the app was opened for, by a notification, a widget or a shortcut. */
data class Opening(val radar: Boolean = false, val place: String? = null, val search: Boolean = false)

/** The whole app. [opening] is what it was opened for, until that has been done. */
@Composable
fun Shell(app: PhoneModel, maps: MapHost?, opening: MutableState<Opening?>, fold: Fold = rememberFold()) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val prefs = state.prefs
    SideEffect { AnimationSpeed.user = prefs.motionSpeed.factor }
    RadarTheme(prefs) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // Beside another app there can be less room than on any phone. Then everything is drawn smaller, so that all of it fits.
            val density = LocalDensity.current
            val smaller = if (maxWidth < NARROWEST) Density(density.density * (maxWidth / NARROWEST), density.fontScale) else density
            CompositionLocalProvider(
                LocalDensity provides smaller, LocalFold provides fold, LocalRoom provides roomFor(maxWidth, maxHeight, fold), LocalMapHost provides maps,
            ) {
                Frame(app, prefs, opening)
            }
        }
    }
}

private val BAR = 64.dp
private val NARROWEST = 320.dp

@Composable
private fun Frame(app: PhoneModel, prefs: UiPrefs, opening: MutableState<Opening?>) {
    val room = LocalRoom.current
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val page = Spot.entries.firstOrNull { it.route != null && route?.startsWith(it.route) == true } ?: Spot.WEATHER
    var radar by rememberSaveable { mutableStateOf(prefs.startOnRadar) }
    var searching by rememberSaveable { mutableStateOf(false) }
    /** Whether the radar grows out of what was touched, as pages do; from the bar it only fades in. */
    var grows by remember { mutableStateOf(false) }
    val messages = remember { SnackbarHostState() }
    val motion = rememberScreenMotion(prefs.transition)

    fun open(spot: Spot) {
        grows = false
        searching = false
        if (spot == Spot.RADAR) { radar = true; return }
        val again = !radar && spot == page
        radar = false
        nav.toTab(spot.route!!, again)
    }
    fun openRadar(place: Place?) {
        grows = true
        radar = true
        place?.let(app.radar::go)
    }
    fun openWeather(place: Place) {
        app.weather.addPlace(place)
        open(Spot.WEATHER)
    }
    val locate = rememberLocate(app, messages)
    LaunchedEffect(opening.value) {
        val o = opening.value ?: return@LaunchedEffect
        opening.value = null
        o.place?.let { id -> if (app.weather.state.value.pages.any { it.id == id }) app.weather.select(id) }
        if (o.radar) openRadar(if (o.place != null) app.weather.state.value.current else null) else open(if (o.search) Spot.PLACES else Spot.WEATHER)
        searching = o.search
    }
    LaunchedEffect(Unit) { for (m in app.messages) launch { messages.tell(m) } }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(app, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { app.stayCurrent() } }

    val wide = room == Room.RAIL || room == Room.PAIR || room == Room.BOOK
    var sky by remember { mutableStateOf(true) }
    Window(prefs, white = when {
        !wide && radar -> mapColors(prefs.radar.map).dark
        !wide && page == Spot.WEATHER && sky -> true
        else -> LocalDark.current
    })

    val shown = if (radar) Spot.RADAR else page
    Around(rail = wide, nav = {
        if (wide) NavigationRail {
            Spacer(Modifier.weight(1f))
            for (s in Spot.entries) NavigationRailItem(s == shown, { open(s) }, { SpotIcon(s, s == shown) }, label = { Text(s.label) })
            Spacer(Modifier.weight(1f))
        } else ShortNavigationBar {
            val position = if (room == Room.PHONE) NavigationItemIconPosition.Top else NavigationItemIconPosition.Start
            for (s in Spot.entries) ShortNavigationBarItem(s == shown, { open(s) }, { SpotIcon(s, s == shown) }, { Text(s.label) }, iconPosition = position)
        }
    }) {
        val below = BAR + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val taken = if (wide) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier.consumeWindowInsets(PaddingValues(bottom = below))
        Box(Modifier.fillMaxSize().then(taken).notesTouch(motion)) {
            CompositionLocalProvider(LocalReachesBottom provides wide) {
                Halves(radar, grows, motion, onBack = { radar = false }, pages = { m, visible ->
                    Pages(nav, motion, m) { gesture ->
                        screen("weather", gesture, motion) {
                            WeatherScreen(
                                app, visible && LocalScreenSettled.current, room == Room.PAIR || room == Room.BOOK, Modifier.fillMaxSize(), onSky = { sky = it }, onRadar = { openRadar(it) },
                                onSearch = { open(Spot.PLACES); searching = true }, onLocate = { locate {} },
                            )
                        }
                        screen("places", gesture, motion) { PlacesScreen(app, visible, searching, { searching = it }, messages, onOpen = ::openWeather, onLocate = { locate { open(Spot.WEATHER) } }) }
                        screen("settings", gesture, motion) { e -> SettingsScreen(app, visible, messages) { id -> if (e.resumed) nav.navigate("settings/$id") } }
                        screen("settings/{id}", gesture, motion) { e -> SettingsPageScreen(app, e.arguments?.getString("id").orEmpty(), messages) { if (e.resumed) nav.popBackStack() } }
                    }
                }, radarPane = { m, visible, steady ->
                    RadarPane(
                        app, visible, m, desk = radar, framed = wide, steady = steady, onForecast = ::openWeather, onLocate = { locate { app.radar.go(it) } },
                        onCredits = { open(Spot.SETTINGS); nav.navigate("settings/about") }, onShare = rememberShare(app),
                    )
                })
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)))
        }
    }
}

private val NavBackStackEntry.resumed get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

/** Opens a tab as it was left, or, touched [again], at its first page. */
private fun NavController.toTab(route: String, again: Boolean) {
    if (again && popBackStack(route, false)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** The bar along the bottom or the rail at the side, and the app in what is left. The app stays the same one when that changes. */
@Composable
private fun Around(rail: Boolean, nav: @Composable () -> Unit, content: @Composable () -> Unit) {
    Layout(listOf(content, nav), Modifier.fillMaxSize()) { (main, bar), room ->
        val b = bar.first().measure(room.copy(minWidth = 0, minHeight = 0))
        val left = if (rail) b.width else 0
        val m = main.first().measure(Constraints.fixed(room.maxWidth - left, room.maxHeight - if (rail) 0 else b.height))
        layout(room.maxWidth, room.maxHeight) {
            m.place(left, 0)
            b.place(0, if (rail) 0 else room.maxHeight - b.height)
        }
    }
}

/** An icon that does a small turn, or a hop, when it is chosen. */
@Composable
private fun SpotIcon(spot: Spot, chosen: Boolean) {
    val at by animateFloatAsState(if (chosen) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "spot")
    Icon(if (chosen) spot.chosen else spot.icon, null, Modifier.graphicsLayer {
        when (spot) {
            Spot.PLACES -> translationY = -8.dp.toPx() * at * (1 - at) * 4
            Spot.RADAR -> rotationZ = 360 * at
            else -> rotationZ = 90 * at
        }
    })
}

/**
 * The pages, and the radar over them or beside them. Where there is room for both, [radar] gives all of it to the map;
 * the pages then leave to the left. The map is there from the first time it is seen and is never made anew.
 */
@Composable
private fun Halves(
    radar: Boolean, grows: Boolean, motion: ScreenMotion, onBack: () -> Unit,
    pages: @Composable (Modifier, visible: Boolean) -> Unit, radarPane: @Composable (Modifier, visible: Boolean, steady: Dp?) -> Unit,
) {
    val room = LocalRoom.current
    val pair = room == Room.PAIR || room == Room.BOOK
    var origin by remember { mutableStateOf<Offset?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val split = when (room) {
            Room.BOOK -> splitAt(LocalFold.current?.hinge, origin, true, constraints.maxWidth).first
            Room.PAIR -> minOf(constraints.maxWidth / 2, with(LocalDensity.current) { 620.dp.roundToPx() })
            else -> constraints.maxWidth
        }
        val change = updateTransition(radar, label = "radar")
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val wide by change.animateFloat({ spatial }, label = "wide") { if (it) 1f else 0f }
        val pagesOn = !radar || change.isRunning
        val radarOn = pair || radar || change.isRunning
        var visited by rememberSaveable { mutableStateOf(false) }
        if (radarOn) SideEffect { visited = true }
        // Held like a book, the map keeps to its side of the hinge, and the pages make way for its tools.
        val moves = room == Room.PAIR

        pages(
            Modifier.layout { it, _ ->
                val placed = it.measure(Constraints.fixed(split, constraints.maxHeight))
                layout(split, constraints.maxHeight) {
                    if (pagesOn) placed.placeWithLayer(0, 0) {
                        if (pair) {
                            translationX = -split * wide.coerceIn(0f, 1f) * if (moves) 1f else 0.3f
                            alpha = 1 - wide.coerceIn(0f, 1f)
                        }
                    }
                }
            }.then(if (pair) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.End)) else Modifier),
            !radar,
        )
        // The one declared last is asked first: panels on the map close before the radar, and the radar before a page.
        BackHandler(radar, onBack)
        if (visited || radarOn) radarPane(
            Modifier.layout { it, _ ->
                val left = if (moves) (split * (1 - wide.coerceIn(0f, 1f))).roundToInt() else 0
                val placed = it.measure(Constraints.fixed(constraints.maxWidth - left, constraints.maxHeight))
                layout(constraints.maxWidth, constraints.maxHeight) { if (radarOn) placed.placeWithLayer(left, 0) { if (!pair) enters(motion, if (grows) motion.kind else ScreenTransition.FADE, wide) } }
            }.then(if (moves) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier),
            radarOn, if (moves) maxWidth else null,
        )
    }
}

/** The way a page comes, for the radar, [p] of the way there. */
private fun GraphicsLayerScope.enters(motion: ScreenMotion, kind: ScreenTransition, p: Float) {
    if (p == 1f) return
    alpha = (p * 2f).coerceIn(0f, 1f)
    when (kind) {
        ScreenTransition.GROW -> {
            scaleX = 0.3f + 0.7f * p
            scaleY = scaleX
            transformOrigin = motion.lastTouch
            shape = RoundedCornerShape(64.dp * (1 - p).coerceIn(0f, 1f))
            clip = true
        }
        ScreenTransition.SLIDE -> translationX = size.width * (1 - p) / 4
        ScreenTransition.RISE -> translationY = size.height * (1 - p) / 4
        ScreenTransition.FADE -> { scaleX = 0.96f + 0.04f * p; scaleY = scaleX; transformOrigin = TransformOrigin.Center }
    }
}

/*
 * The back gesture scrubs these with the finger, like Android's Settings. A swipe usually lets go
 * at a third of the way or less, so the shrink is front-loaded (it shows from the start of the
 * drag) while the slide and fade are back-loaded: barely visible while dragging, then the screen
 * leaves toward the side the finger was moving to as soon as you let go. predictiveBack adds the
 * rounded corners, the finger tracking and the dimmed screen underneath.
 */
private const val GESTURE = 400

private val gestureExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { edge ->
    val side = if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
    scaleOut(tween(GESTURE, easing = LinearOutSlowInEasing), targetScale = 0.9f, transformOrigin = TransformOrigin.Center) +
        slideOutHorizontally(tween(GESTURE, easing = EaseInCubic)) { side * it / 3 } +
        // Opaque through the first half, so the screen underneath never ghosts through it mid-drag.
        fadeOut(
            keyframes {
                durationMillis = GESTURE
                1f at GESTURE / 2 using LinearEasing
            },
        )
}

// No scale here: the revealed screen fills the window, so the dimming covers all of it.
private val gestureEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { fadeIn(tween(GESTURE, easing = LinearEasing), initialAlpha = 0.5f) }

/** From one tab to another is no way deeper into the app, so the new one only fades in, a little smaller at first. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() = initialState.destination.route in TABS && targetState.destination.route in TABS
private val TABS = Spot.entries.mapNotNull { it.route }

@Composable
private fun Pages(nav: NavHostController, motion: ScreenMotion, modifier: Modifier, build: NavGraphBuilder.(BackGestureState) -> Unit) {
    val gesture = rememberBackGesture()
    val come = fadeIn(tween(220, 60)) + scaleIn(tween(280, 60, LinearOutSlowInEasing), 0.96f)
    val go = fadeOut(tween(90))
    NavHost(
        nav, "weather",
        // A solid background so screens never show through each other mid-transition.
        modifier.background(MaterialTheme.colorScheme.background),
        enterTransition = { if (betweenTabs()) come else motion.enter(targetState.id) },
        exitTransition = { if (betweenTabs()) go else motion.exit(targetState.id) },
        popEnterTransition = { if (betweenTabs()) come else motion.popEnter(initialState.id) },
        popExitTransition = { if (betweenTabs()) go else motion.popExit(initialState.id) },
        predictivePopEnterTransition = gestureEnter,
        predictivePopExitTransition = { edge -> motion.gestureStarted(); gestureExit(edge) },
    ) { build(gesture) }
}

/** A destination with the Settings-style back gesture and the settled flag for fold layouts. */
private fun NavGraphBuilder.screen(route: String, gesture: BackGestureState, motion: ScreenMotion, content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit) {
    composable(route) { entry ->
        val settled = transition.currentState == transition.targetState
        Box(Modifier.fillMaxSize().roundedWhileMoving(this, motion, entry.id).predictiveBack(this, gesture)) {
            CompositionLocalProvider(LocalScreenSettled provides settled) { content(entry) }
        }
    }
}

/** What concerns the window itself: the color of the icons in the status bar, whether the screen may go dark, and which way up it is. */
@Composable
private fun Window(prefs: UiPrefs, white: Boolean) {
    val view = LocalView.current
    val dark = LocalDark.current
    val activity = LocalActivity.current
    SideEffect { view.keepScreenOn = prefs.keepScreenOn }
    LaunchedEffect(activity, white, dark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !white; isAppearanceLightNavigationBars = !dark }
    }
    LaunchedEffect(prefs.screenLock) {
        activity?.requestedOrientation = when (prefs.screenLock) {
            ScreenLock.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            ScreenLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        }
    }
}
