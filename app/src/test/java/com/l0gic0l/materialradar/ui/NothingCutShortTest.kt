package com.l0gic0l.materialradar.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.adaptive.Fold
import com.l0gic0l.materialradar.ui.settings.SettingsActions
import com.l0gic0l.materialradar.ui.settings.settingsPages
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** A walk through the whole app where it has the least room: no page may drop a letter, least of all of a number. */
class NothingCutShortTest : InShell() {
    /** What was cut, by the page that was open then; what stays there behind the next pages is not said again. */
    private val cut = linkedMapOf<String, String>()

    private fun scrollers(more: Boolean) = compose.onAllNodes(SemanticsMatcher("scrolls") { n ->
        n.boundsInRoot.width > 1 && n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { !more || it.value() < it.maxValue() } == true
    }).fetchSemanticsNodes()
    private fun scroll(by: Float, more: Boolean = false) {
        val lists = scrollers(more)
        compose.runOnUiThread { lists.forEach { it.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, by) } }
        compose.waitForIdle()
    }

    /** Down to the end of whatever scrolls. */
    private fun read(page: String) {
        fun look() { compose.waitForIdle(); compose.cutShort().forEach { cut.putIfAbsent(it, page) } }
        look()
        repeat(24) {
            if (scrollers(more = true).isEmpty()) return
            scroll(500f, more = true)
            look()
        }
    }
    private fun press(name: String) { compose.onNodeWithContentDescription(name).performClick(); compose.waitForIdle() }

    private fun walk(point: (Float, Float) -> Offset = { w, h -> Offset(w / 2, h * 0.35f) }) {
        // Rolling digits are not a text that could be read here; without motion they are.
        start(still.copy(reduceMotion = true))
        read("weather")
        go("Radar")
        radarReady()
        // Held like a book, the layers lie open beside the map from the start.
        if (!fold.book) press("Layers")
        read("overlays")
        for (tab in listOf("Radar", "Map", "Loop")) {
            scroll(-20_000f)
            compose.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
            read("layers, $tab")
        }
        for (panel in listOf("Radar stations", "Past storms")) {
            if (!fold.book) press("Close")
            press(panel)
            read(panel)
            if (fold.book) press("Close")
        }
        if (!fold.book) press("Close")
        compose.onRoot().performTouchInput { click(point(width.toFloat(), height.toFloat())) }
        compose.until { app.radar.tapped?.loading == false }
        read("a point on the map")
        go("Places")
        read("places")
        for (p in settingsPages(UiPrefs(), SettingsActions(), Fixtures.us, "1.2.0")) {
            go("Settings")
            read("settings")
            scroll(-20_000f)
            compose.onNode(hasText(p.title) and !isSelectable()).performScrollTo().performClick()
            read("settings, ${p.title}")
            back()
        }
        assertEquals("", cut.entries.joinToString("\n") { (text, page) -> "$page: $text" })
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    @Test fun onAPhone() = walk()

    @Config(qualifiers = "w344dp-h882dp-xhdpi")
    @Test fun onACoverScreen() = walk()

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun onTheSmallestPhone() = walk()

    /** The smaller part of an unfolded phone's screen, beside another app. */
    @Config(qualifiers = "w250dp-h701dp-xhdpi")
    @Test fun inANarrowWindow() {
        walk()
        // Everything is drawn smaller there but the map, which has a scale of its own.
        assertEquals(250.dp, app.radar.map.size!!.width)
    }

    @Config(qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.3f)
    @Test fun onASmallPhoneWithLargeLetters() = walk()

    @Config(qualifiers = "w852dp-h883dp-xhdpi")
    @Test fun unfoldedBesideTheRadar() = walk { w, h -> Offset(w * 0.6f, h * 0.35f) }

    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    @Test fun onHalfAPhoneHeldLikeABook() {
        fold = Fold(book = true, hinge = Rect(836f, 0f, 846f, 1402f))
        walk { w, h -> Offset(w * 0.75f, h * 0.7f) }
    }
}
