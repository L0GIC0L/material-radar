package com.l0gic0l.materialradar.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.test.onAllNodesWithText
import androidx.window.layout.FoldingFeature.Orientation.Companion.HORIZONTAL
import androidx.window.layout.FoldingFeature.Orientation.Companion.VERTICAL
import androidx.window.layout.FoldingFeature.State.Companion.FLAT
import androidx.window.layout.FoldingFeature.State.Companion.HALF_OPENED
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config

/** All the way from what the phone says about its hinge to the layout. The other tests hand the fold to the app. */
@Config(qualifiers = "w841dp-h701dp-xhdpi")
class HingeTest : InShell() {
    @get:Rule(order = -1) val phone = WindowLayoutInfoPublisherRule()

    @Test fun theLayoutFollowsThePhone() {
        app = modelOf(folder.root, still)
        compose.setContent { Shell(app, remember { StandInMap() }, opening) }
        ready()
        go("Radar")
        val flat = listOf(FoldingFeature(compose.activity, state = FLAT, orientation = VERTICAL))
        val book = listOf(FoldingFeature(compose.activity, state = HALF_OPENED, orientation = VERTICAL))
        val laptop = listOf(FoldingFeature(compose.activity, state = HALF_OPENED, orientation = HORIZONTAL))
        repeat(3) {
            for ((name, hinge) in listOf("flat" to flat, "book" to book, "laptop" to laptop, "book" to book, "cover" to emptyList(), "laptop" to laptop)) {
                phone.overrideWindowLayoutInfo(TestWindowLayoutInfo(hinge))
                compose.waitForIdle()
                // Half open, all that can be switched on lies beside the map without being asked for.
                val split = compose.onAllNodesWithText("Storm tracks").fetchSemanticsNodes().isNotEmpty()
                assertEquals("$name, round $it", name == "book" || name == "laptop", split)
            }
        }
    }
}
