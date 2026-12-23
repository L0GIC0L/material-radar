package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w720dp-h560dp-xhdpi")
class GlyphTest {
    @get:Rule val compose = createComposeRule()

    private val codes = listOf(0, 1, 2, 3, 45, 51, 61, 65, 66, 73, 75, 95, 96)

    private fun sheet(mode: ThemeMode) {
        compose.setContent {
            Column {
                for (style in IconStyle.entries) RadarTheme(UiPrefs(theme = mode, dynamicColor = false, icons = style)) {
                    Surface {
                        Column(Modifier.padding(8.dp)) {
                            Text(style.label)
                            for (day in listOf(true, false)) Row { for (c in codes) WeatherIcon(c, day, Modifier.padding(4.dp), size = 46.dp) }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/glyphs_${mode.name.lowercase()}.png")
        assertEquals("each is named for those who cannot see it", 3, compose.onAllNodesWithContentDescription("Sunny").fetchSemanticsNodes().size)
    }

    @Test fun dark() = sheet(ThemeMode.DARK)
    @Test fun light() = sheet(ThemeMode.LIGHT)
}
