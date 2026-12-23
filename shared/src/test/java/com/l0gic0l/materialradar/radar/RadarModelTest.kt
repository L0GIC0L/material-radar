package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.map.MapColors
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class RadarModelTest {
    @get:Rule val folder = TemporaryFolder()

    /** Seconds before the recorded warnings and reports. */
    private val start = Instant.parse("2026-12-23T00:14:00Z").epochSecond
    private lateinit var radar: FakeRadar
    private val asked = mutableListOf<String>()

    private val norman = Place("n", "Norman", "Oklahoma", LatLon(35.2, -97.4))
    private val looks = RadarModel.Setup(
        RadarPrefs(autoPlay = false, ahead = LookAhead.OFF), Units.forLocale(Locale.US, false), ZoneId.of("America/New_York"),
        Tones(0xFFD0BCFF.toInt(), 0xFFEFB8C8.toInt(), 0xFFF2B8B5.toInt(), dark = true), MapColors.of(MapStyle.DARK, true, 0, 0, 0),
    )

    private fun TestScope.model(setup: RadarModel.Setup = looks, place: Place? = norman, shown: Boolean = true): RadarModel {
        radar = FakeRadar { start + testScheduler.currentTime / 1000 }
        val web = object : Web {
            override suspend fun bytes(url: String, maxAge: Int): ByteArray {
                asked += url
                val file = when { "sbw" in url -> "overlays/warnings.json"; "spcwatch" in url -> "overlays/watches.json"; "nexrad_attr" in url -> "overlays/cells.json"; "v1/forecast" in url -> "weather/forecast.json"; "alerts/active" in url -> "weather/alerts.json"; else -> null }
                return if (file != null) RadarModelTest::class.java.getResource("/$file")!!.readBytes() else radar.bytes(url, maxAge)
            }
        }
        val io = StandardTestDispatcher(testScheduler)
        val weather = Weather(web, Store(folder.root), backgroundScope, io) { Instant.ofEpochSecond(start + testScheduler.currentTime / 1000) }
        if (place != null) weather.addPlace(place)
        return RadarModel(web, backgroundScope, weather, io) { start + testScheduler.currentTime / 1000 }.also {
            if (!shown) return@also
            it.setup(setup)
            it.map.sized(DpSize(400.dp, 700.dp))
            it.show(true)
        }
    }
    private fun TestScope.wait(seconds: Int) { advanceTimeBy(seconds * 1000L); runCurrent() }

    @Test fun startsAtTheChosenPlace() = runTest {
        val m = model()
        assertEquals(norman.at, m.map.eye.center)
        wait(8)
        assertTrue(m.engine.state.value.loaded.isNotEmpty())
        assertTrue("Norman" in m.map.pins)
        assertTrue("warnings are on from the start", "#ff2d2d" in m.map.marks.json)
        assertTrue(m.map.style.contains("\"roads-small\""))
    }

    @Test fun withoutAPlaceTheWholeCountryIsShown() = runTest {
        val m = model(place = null)
        assertTrue(m.map.eye.zoom < 4)
        assertTrue(m.map.eye.center in Mosaic.Region.CONUS)
    }

    private fun RadarModel.moves() = generateSequence { map.moves.tryReceive().getOrNull() }.map { it.at }.toList()

    @Test fun thePlaceThatIsChosenIsShown() = runTest {
        val m = model(place = null)
        wait(1)
        m.weather.addPlace(norman)
        wait(1)
        assertEquals("the first one", listOf(norman.at), m.moves())
        val home = Place(Place.HERE, "Tulsa", "Oklahoma", LatLon(36.15, -95.99))
        m.weather.setHere(home)
        wait(1)
        assertEquals("only found, not chosen", emptyList<LatLon>(), m.moves())
        m.weather.select(Place.HERE)
        wait(1)
        assertEquals(listOf(home.at), m.moves())
        m.weather.setHere(home.copy(at = LatLon(36.3, -95.8)))
        m.weather.renamePlace("n", "Grandma")
        wait(1)
        assertEquals("the map does not run after the phone", emptyList<LatLon>(), m.moves())
    }

    /** Nobody opens the radar to see it fly there first. */
    @Test fun aPlaceChosenBeforeTheRadarWasOpenedIsWhereItStarts() = runTest {
        val m = model(place = null, shown = false)
        wait(1)
        m.weather.addPlace(norman)
        wait(1)
        assertEquals(norman.at, m.map.eye.center)
        assertEquals(RadarModel.NEAR, m.map.eye.zoom, 0.0)
        assertEquals(emptyList<LatLon>(), m.moves())
    }

    @Test fun tappingTellsWhatIsThere() = runTest {
        val m = model()
        wait(8)
        val warned = Overlays.warnings(RadarModelTest::class.java.getResource("/overlays/warnings.json")!!.readText(), Wording(looks.units, looks.zone, Instant.ofEpochSecond(start))).first { it.title == "Tornado Warning" }
        val inside = warned.rings[0].let { r -> LatLon(r.dropLast(1).map { it.lat }.average(), r.dropLast(1).map { it.lon }.average()) }
        m.map.go(inside)
        m.map.onTap(inside)
        assertEquals("Tornado Warning", m.tapped!!.marks.first().title)
        assertNull(m.tapped!!.forecast)
        wait(2)
        assertNotNull("the weather there comes after it", m.tapped!!.forecast)
        assertTrue("\"tap\"" in m.map.pins)
        m.dismiss()
        assertNull(m.tapped)
        assertTrue("\"tap\"" !in m.map.pins)
    }

    @Test fun aStationIsLookedThroughWhenTapped() = runTest {
        val m = model(looks.copy(prefs = looks.prefs.copy(overlays = setOf(Overlay.SITES))))
        wait(8)
        val site = Sites.of("KTLX")!!
        m.map.onTap(site.at)
        assertNull(m.tapped)
        assertEquals(Mode.Site("KTLX", velocity = false), m.engine.state.value.mode)
        assertEquals(site, m.site)
        m.velocity(true)
        assertEquals(Mode.Site("KTLX", velocity = true), m.engine.state.value.mode)
        m.live()
        assertEquals(Mode.Live, m.engine.state.value.mode)
        assertNull(m.site)
    }

    @Test fun lookingBackTakesTheWarningsAlong() = runTest {
        val m = model()
        wait(8)
        m.replay(GreatStorm.MOORE.from)
        wait(10)
        assertEquals(Mode.Past(GreatStorm.MOORE.from), m.engine.state.value.mode)
        assertTrue(asked.any { "sbw.geojson?ts=2013-05-20T19:15:00Z" in it })
        val last = m.engine.state.value.slots.lastIndex
        m.engine.seek(last)
        wait(3)
        assertTrue("they follow the timeline", asked.any { "sbw.geojson?ts=2013-05-20T21:15:00Z" in it })
        m.live()
        wait(8)
        assertTrue(m.engine.state.value.slots.last().time > start - 600)
    }

    @Test fun rememberedWhereItWasLeft() = runTest {
        val m = model()
        m.map.moved(com.l0gic0l.materialradar.map.Eye(LatLon(41.0, -90.0), 6.5, 0.0))
        m.map.rested()
        val again = RadarModel(radar, backgroundScope, m.weather, StandardTestDispatcher(testScheduler)) { start }
        assertEquals(LatLon(41.0, -90.0), again.map.eye.center)
    }

    @Test fun whatIsHiddenDoesNothing() = runTest {
        val m = model()
        wait(8)
        m.show(false)
        val before = asked.size
        wait(300)
        assertEquals(before, asked.size)
    }
}
