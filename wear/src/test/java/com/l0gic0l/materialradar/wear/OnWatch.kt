package com.l0gic0l.materialradar.wear

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.map.MapHost
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.StandInLocator
import com.l0gic0l.materialradar.ui.StandInMap
import com.l0gic0l.materialradar.ui.StormWeb
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.cutShort
import com.l0gic0l.materialradar.ui.far
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.until
import com.l0gic0l.materialradar.ui.weatherOf
import com.l0gic0l.materialradar.wear.ui.Opening
import com.l0gic0l.materialradar.wear.ui.WatchShell
import java.time.Instant
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

const val LARGE = RobolectricDeviceQualifiers.WearOSLargeRound
const val SMALL = RobolectricDeviceQualifiers.WearOSSmallRound

/** For what a pager keeps ready beside the screen. */
private val isOnScreen = SemanticsMatcher("on the screen") { n -> n.boundsInRoot.let { it.width > 1 && it.height > 1 } }

/** Shows the watch app with the recorded weather. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = LARGE)
abstract class OnWatch {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    protected var time: Instant = Fixtures.recorded
    protected lateinit var web: StormWeb
    protected lateinit var app: AppModel
    protected val locator = StandInLocator()
    protected val opening = mutableStateOf<Opening?>(null)
    protected val still = UiPrefs(dynamicColor = false, radar = RadarPrefs(autoPlay = false))

    protected fun start(prefs: UiPrefs = still, places: List<Place> = listOf(home, away, far), rain: String? = null, first: Opening? = null, down: List<String> = emptyList(), map: MapHost = StandInMap()) {
        web = StormWeb(rain) { time.epochSecond }
        web.down += down
        val clock = { time }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        app = AppModel(web, weatherOf(folder.root, prefs, web, places, scope, clock), locator, scope, Dispatchers.Main.immediate, clock, Fixtures.zone)
        opening.value = first
        compose.setContent { WatchShell(app, map, opening) }
        if (places.isNotEmpty() && down.isEmpty()) ready()
    }

    protected fun ready() = compose.until { app.weather.state.value.current?.id.let { app.weather.reports.value[it]?.forecast != null && app.weather.status.value[it]?.loading == false } }

    /** The list on the screen, and not the pager it may be a page of. */
    private fun list(): SemanticsNodeInteraction = compose.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and isOnScreen)

    /** Scrolls to where [to] is. */
    protected fun scroll(to: String): SemanticsNodeInteraction {
        list().performScrollToNode(hasText(to, substring = true) or hasContentDescription(to, substring = true))
        compose.waitForIdle()
        return compose.onAllNodes(hasText(to, substring = true) or hasContentDescription(to, substring = true)).filter(isOnScreen).onFirst().assertIsDisplayed()
    }

    protected fun tap(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }
    protected fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }

    /** Cut to the shape of the watch. Nothing written there may have to be guessed. */
    protected fun shot(name: String) {
        compose.waitForIdle()
        assertEquals("cut short in $name", emptyList<String>(), compose.cutShort())
        compose.onAllNodes(isRoot()).onFirst().captureRoboImage("src/test/screenshots/wear_$name.png", RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(applyDeviceCrop = true)))
    }

    /** That nothing written here is cut off by the round edge. The corners around letters are empty, hence the [slack] in dp. */
    protected fun assertInTheCircle(vararg texts: String, slack: Float = 4f) {
        val root = compose.onRoot().fetchSemanticsNode()
        val density = root.layoutInfo.density.density
        val r = root.size.width / 2f
        for (text in texts) {
            val b = compose.onNodeWithText(text, substring = true).fetchSemanticsNode().boundsInRoot
            val out = listOf(b.topLeft, b.topRight, b.bottomLeft, b.bottomRight).maxOf { hypot(it.x - r, it.y - r) } - r
            assertTrue("\"$text\" reaches ${out / density} dp beyond the round edge", out <= slack * density)
        }
    }
}
