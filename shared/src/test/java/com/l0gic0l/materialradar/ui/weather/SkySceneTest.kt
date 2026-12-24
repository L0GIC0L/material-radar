package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.data.ThemeMode
import kotlin.math.hypot
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w1000dp-h1130dp-mdpi")
class SkySceneTest {
    @get:Rule val compose = createComposeRule()

    private fun sheet(theme: ThemeMode, name: String) {
        val all = listOf(
            "Clear" to Triple(Condition(Sky.CLEAR), 0, 40.0), "Sunset" to Triple(Condition(Sky.MOSTLY_CLEAR), 20, 2.0), "Dusk" to Triple(Condition(Sky.PARTLY_CLOUDY), 45, -4.0), "Night" to Triple(Condition(Sky.CLEAR), 0, -30.0),
            "Partly" to Triple(Condition(Sky.PARTLY_CLOUDY), 50, 35.0), "Cloudy" to Triple(Condition(Sky.CLOUDY), 100, 30.0), "Fog" to Triple(Condition(Sky.FOG), 100, 12.0), "Cloudy night" to Triple(Condition(Sky.PARTLY_CLOUDY), 60, -30.0),
            "Drizzle" to Triple(Condition(Sky.DRIZZLE), 100, 30.0), "Rain" to Triple(Condition(Sky.RAIN, 2), 100, 30.0), "Heavy rain" to Triple(Condition(Sky.RAIN, 3), 100, 20.0), "Rain at night" to Triple(Condition(Sky.RAIN, 2), 100, -30.0),
            "Snow" to Triple(Condition(Sky.SNOW, 2), 100, 20.0), "Snow at night" to Triple(Condition(Sky.SNOW, 3), 100, -30.0), "Thunder" to Triple(Condition(Sky.THUNDER, 2), 100, 30.0), "Freezing rain" to Triple(Condition(Sky.FREEZING_RAIN, 2), 100, 10.0),
        )
        compose.setContent {
            RadarTheme(UiPrefs(theme = theme, dynamicColor = false)) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp)) {
                        for (row in all.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((label, s) in row) Column {
                                SkyScene(SkyState(s.first, s.second, s.third, if (s.third > 25) 0.45f else 0.8f, 0.62f, false, 5f), Modifier.size(240.dp, 250.dp), active = false, open = s.third > 25)
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/sky_$name.png")
    }

    @Test fun light() = sheet(ThemeMode.LIGHT, "light")
    @Test fun dark() = sheet(ThemeMode.DARK, "dark")

    @Test fun aSkyFullOfWordsCanDoWithoutItsMoon() {
        val night = SkyState(Condition(Sky.CLEAR), 0, -40.0, 0.5f, 0.5f, false, 3f)
        fun bright(disc: Boolean) = skyPicture(night, lightColorScheme(), false, DpSize(160.dp, 54.dp), Density(2f), disc = disc).toPixelMap().let { p -> (0 until p.width).sumOf { x -> (0 until p.height).count { y -> p[x, y].luminance() > 0.6f } } }
        assertTrue("${bright(true)}", bright(true) > 1000)
        assertTrue("${bright(false)}", bright(false) < 100)
    }

    @Test fun inANarrowSkyTheMoonLeavesRoomForTheNumber() {
        val night = SkyState(Condition(Sky.CLEAR), 0, -40.0, 0.5f, 0.5f, false, 3f)
        for (w in 130..260 step 10) {
            val p = skyPicture(night, lightColorScheme(), false, DpSize(w.dp, 170.dp), Density(1f)).toPixelMap()
            val left = (0 until p.width).first { x -> (0 until p.height).count { y -> p[x, y].luminance() > 0.6f } > 5 }
            assertTrue("it begins at $left of $w", left >= w * 0.7f)
        }
    }

    @Test fun onARoundScreenItStandsBesideTheNumber() {
        for (c in 0..20) for (h in 0..10) {
            val course = c / 20f
            val p = discOnRound(course, h / 10f)
            assertTrue("cut off at $course, $h", hypot(p.x - 0.5f, p.y - 0.5f) + ROUND_MOON <= 0.5f)
            // Three digits with their degree sign take a little more than half of the width.
            assertTrue("in the number at $course, $h", if (course < 0.5f) p.x + ROUND_MOON <= 0.24f else p.x - ROUND_MOON >= 0.76f)
            assertTrue("in the name of the place", p.y - ROUND_MOON >= 0.22f)
        }
        assertTrue("higher at noon", discOnRound(0.4f, 1f).y < discOnRound(0.1f, 0.3f).y)
    }

    @Test fun inTheStillPictureForAWatchToo() {
        val night = SkyState(Condition(Sky.CLEAR), 0, -40.0, 0.2f, 0.5f, false, 3f)
        val p = skyPicture(night, lightColorScheme(), true, DpSize(200.dp, 200.dp), Density(1f), watch = true).toPixelMap()
        fun bright(columns: IntRange) = columns.sumOf { x -> (0 until 200).count { y -> p[x, y].luminance() > 0.6f } }
        assertTrue("the moon", bright(12..48) > 400)
        assertTrue("room for the number", bright(50..150) < 60)
    }

    @Test fun followsTheSunOfThePlace() {
        val now = Fixtures.pittsburgh.now
        val zone = ZoneId.of("America/New_York")
        val at = LatLon(40.44, -80.0)
        fun state(time: String) = SkyState.of(now, at, zone, Instant.parse(time))
        val morning = state("2026-12-22T13:30:00Z")
        val noon = state("2026-12-22T17:20:00Z")
        val evening = state("2026-12-22T21:15:00Z")
        assertTrue(morning.altitude > 0 && morning.course < 0.4f)
        assertEquals("over the south at noon", 0.5f, noon.course, 0.03f)
        assertTrue(evening.course > 0.6f)
        val midnight = state("2026-12-23T05:20:00Z")
        assertTrue(midnight.altitude < -50)
        assertEquals(0.5f, midnight.course, 0.05f)
    }
}
