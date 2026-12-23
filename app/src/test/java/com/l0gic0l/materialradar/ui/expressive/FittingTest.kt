package com.l0gic0l.materialradar.ui.expressive

import android.app.Application
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "xhdpi", fontScale = 1.3f)
class FittingTest {
    @get:Rule val compose = createComposeRule()

    /** Digits that roll stand side by side one by one, and each is rounded up to a whole pixel. */
    @Test fun rollingDigitsKeepToTheRoomToo() {
        val room = 149
        val wide = mutableMapOf<String, Int>()
        val texts = listOf("30.00 inHg", "11:59 PM", "762.0 mmHg", "1,016 hPa", "8")
        compose.setContent {
            val style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            for (t in texts) Row(Modifier.horizontalScroll(rememberScrollState())) { RollingText(t, Modifier.onSizeChanged { wide[t] = it.width }, fitted(style, room, t)) }
        }
        compose.waitForIdle()
        // Close to the room, or this would not say anything.
        assertTrue("$wide", wide.getValue("30.00 inHg") > room - 15)
        assertTrue("$wide in $room", wide.values.all { it in 1..room })
    }

    /** With no room at all the letters would be smaller than nothing. */
    @Test fun nothingGetsTooSmallToBeRead() {
        val sizes = mutableListOf<Float>()
        compose.setContent { for (room in listOf(0, 5, 40)) for (t in listOf("30.00 inHg", "")) sizes += fitted(MaterialTheme.typography.titleMedium, room, t).fontSize.value }
        compose.waitForIdle()
        assertTrue("$sizes", sizes.all { it > 7.9f })
    }
}
