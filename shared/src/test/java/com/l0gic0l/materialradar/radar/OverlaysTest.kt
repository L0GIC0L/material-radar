package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.StateJson
import com.l0gic0l.materialradar.data.Web
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlaysTest {
    private fun read(name: String) = javaClass.getResource("/overlays/$name")!!.readText()
    private val now = Instant.parse("2026-12-23T00:15:00Z")
    private val us = Wording(Units.forLocale(Locale.US, false), ZoneId.of("America/New_York"), now)
    private val metric = Wording(Units.forLocale(Locale.GERMANY, true), ZoneId.of("Europe/Berlin"), now)

    @Test fun warnings() {
        val marks = Overlays.warnings(read("warnings.json"), us)
        val tornado = marks.first { it.title == "Tornado Warning" }
        assertEquals(Shape.AREA, tornado.shape)
        assertEquals("Until 7:45 PM\nHail up to 1 in\nTornado: radar indicated", tornado.text)
        assertEquals(0xFFFF2D2D.toInt(), tornado.color)
        assertEquals("https://mesonet.agron.iastate.edu/api/1/nwstext/202612230010-KOUN-WFUS54-TOROUN", tornado.more)
        assertTrue("above a flood warning", tornado.rank > marks.first { it.title == "Flood Warning" }.rank)
        assertEquals("Until 8:00 PM\nHail up to 1 in\nGusts up to 60 mph", marks.first { it.title == "Severe Thunderstorm Warning" }.text)
        assertTrue(marks.first { it.title == "Flood Warning" }.text.startsWith("Until Tuesday, January 12"))
        // The same with other units, and nothing once it has passed.
        assertTrue("Gusts up to 97 km/h" in Overlays.warnings(read("warnings.json"), metric).first { it.title == "Severe Thunderstorm Warning" }.text)
        assertTrue(Overlays.warnings(read("warnings.json"), us.copy(now = Instant.parse("2026-12-23T00:50:00Z"))).none { it.title == "Tornado Warning" })
    }

    @Test fun watches() {
        val m = Overlays.watches(read("watches.json"), us)
        assertEquals("Tornado Watch 731", m.first().title)
        assertEquals("Until 10:00 PM\nHail up to 1.5 in\nGusts up to 69 mph", m.first().text)
        assertTrue(m.first().dashed)
    }

    /** On the map a watch has its number, and the weather service sends the same one without. */
    @Test fun theSameWarningTwice() {
        val alerts = Nws.parseAlerts(Fixtures.bytes("weather/alerts.json").decodeToString())
        val warning = alerts.first { it.event == "Tornado Warning" }
        fun mark(title: String) = Mark(Shape.POINT, listOf(listOf(LatLon(0.0, 0.0))), 0, title)
        assertTrue(mark("Tornado Warning").isAbout(warning))
        assertTrue(mark("Tornado Watch 731").isAbout(warning.copy(event = "Tornado Watch")))
        assertFalse(mark("Tornado Watch 731").isAbout(warning))
        assertFalse(mark("Severe Thunderstorm Watch 732").isAbout(warning.copy(event = "Tornado Watch")))
    }

    /** Each service wants the time in its own way, and answers any other with an error. */
    @Test fun lookingBackAsksForWhatWasInForceThen() = runTest {
        val asked = mutableListOf<String>()
        val web = object : Web { override suspend fun bytes(url: String, maxAge: Int): ByteArray { asked += url; return """{"features":[]}""".encodeToByteArray() } }
        Overlays.load(web, Overlay.WARNINGS, Viewport(LatLon(35.3, -97.5), 6.5, 411f, 700f), us, Instant.parse("2013-05-20T20:00:00Z"), null)
        assertEquals(setOf("https://mesonet.agron.iastate.edu/json/spcwatch.py?ts=201305202000", "https://mesonet.agron.iastate.edu/geojson/sbw.geojson?ts=2013-05-20T20:00:00Z"), asked.toSet())
    }

    @Test fun storms() {
        val cells = Overlays.cells(read("cells.json"))
        val c = cells.first { it.id == "P1" && it.radar == "POE" }
        assertTrue(c.tornado)
        assertEquals("they are heading northeast when they come from the southwest", 44.0, c.heading, 0.1)
        val marks = Overlays.storm(c, null, us)
        val point = marks.first { it.shape == Shape.POINT }
        assertEquals(Sign.TORNADO, point.icon)
        assertEquals("Storm with rotation", point.title)
        assertEquals("Moving NE at 22 mph\nEcho 64 dBZ, top 26,400 ft\nHail up to 1.25 in", point.text)
        val track = marks.first { it.shape == Shape.LINE }
        assertEquals("one hour", 19 * 1852.0, track.rings[0].first().distanceTo(track.rings[0].last()), 200.0)
        assertTrue("top 8.0 km" in Overlays.storm(c, null, metric).first { it.shape == Shape.POINT }.text)
    }

    /** Whether and when a storm gets to a place, if it goes on as it does. */
    @Test fun arrival() {
        val c = Cell(LatLon(40.0, -80.0), "PBZ", "A1", heading = 90.0, speed = 20.0, dbz = 60, top = 30.0, hail = 0.0, rotation = 0, tornado = false, time = now.epochSecond)
        val ahead = c.at.travel(90.0, 36_000.0)
        assertEquals(1800.0, (c.arrival(ahead)!!.epochSecond - now.epochSecond).toDouble(), 30.0)
        assertNull("behind it", c.arrival(c.at.travel(270.0, 36_000.0)))
        assertNull("it passes far to the north", c.arrival(ahead.travel(180.0, 25_000.0)))
        assertNotNull("a near miss counts", c.arrival(ahead.travel(180.0, 6_000.0)))
        assertNull("too far away to tell", c.arrival(c.at.travel(90.0, 200_000.0)))
        assertNull("it stands still", c.copy(speed = 0.0).arrival(ahead))
        val said = Overlays.storm(c, "Home" to ahead, us).first { it.shape == Shape.POINT }.text
        assertTrue(said, "Could reach Home around 7:45 PM" in said)
    }

    @Test fun reports() {
        val m = Overlays.reports(read("reports.json"), us)
        val hail = m.first { it.icon == Sign.HAIL }
        assertEquals("Hail, 1 in", hail.title)
        assertTrue(hail.text, hail.text.startsWith("Tyro, KS\n6:49 PM") || hail.text.startsWith("1 W Mclean, TX\n3:29 PM"))
        assertEquals("Thunderstorm gust, 60 mph", m.first { it.icon == Sign.WIND && "Thunderstorm" in it.title && "," in it.title }.title)
        assertEquals("Thunderstorm wind damage", m.first { "damage" in it.title }.title)
        assertEquals("Snow, 1 in", m.first { it.icon == Sign.SNOW && "Snow," in it.title }.title)
        assertEquals("Snow, 2.5 cm", Overlays.reports(read("reports.json"), metric).first { it.icon == Sign.SNOW && "Snow," in it.title }.title)
        assertEquals("Blizzard", m.first { "Blizzard" in it.title }.title)
        assertTrue("no codes in the text", m.none { "&&" in it.text })
    }

    @Test fun outlook() {
        val m = Overlays.outlook(read("outlook.json"), us)
        val slight = m.last()
        assertEquals("Slight risk (2 of 5)", slight.title)
        assertEquals("Scattered severe storms possible\nUntil 7:00 AM", slight.text)
        assertEquals(0xFFFFE066.toInt(), slight.color)
        assertTrue("the worse risk is on top", m.map { it.rank } == m.map { it.rank }.sorted())
    }

    @Test fun fronts() {
        val m = Overlays.fronts(read("fronts.txt"), us)
        val low = m.first { it.title == "Low pressure" && it.label.endsWith("994") }
        assertEquals("L\n994", low.label)
        assertEquals(LatLon(35.5, -101.8), low.rings[0][0])
        assertEquals("29.35 inHg at 4 PM", low.text)
        val highs = m.filter { it.title == "High pressure" }
        assertEquals("a line that goes on below still counts", 10, highs.size)
        val cold = m.first { it.icon == Sign.COLD }
        assertEquals(LatLon(43.8, -91.7), cold.rings[0].first())
        assertEquals(LatLon(36.5, -98.2), cold.rings[0].last())
        assertTrue("bends smoothly", cold.rings[0].size > 15)
        assertEquals(setOf("Cold front", "Warm front", "Stationary front", "Occluded front", "Trough"), m.filter { it.shape == Shape.LINE }.map { it.title }.toSet())
    }

    @Test fun quakesAndFires() {
        val q = Overlays.quakes(read("quakes.json"), us).first { it.title == "Magnitude 3.8" }
        assertEquals("3 km NE of San Ramon, CA\n6:23 PM, 5.7 mi deep", q.text)
        val f = Overlays.fires(read("fires.json").replace("\"RX\"", "\"WF\"").replace("\"PercentContained\":null", "\"PercentContained\":40"), us)
        assertEquals("Blue Mt Pile Burning fire", f[0].title.replace("2026 ", "").replace(" Rx", ""))
        assertEquals("1,215 acres, 40% contained\nSince January 2", f[0].text)
        assertTrue("burning on purpose is not a wildfire", Overlays.fires(read("fires.json"), us).isEmpty())
    }

    @Test fun aviation() {
        val s = Overlays.sigmets(read("sigmets.json"), us)
        assertTrue(s.any { it.title == "SIGMET: thunderstorms" } && s.any { it.title == "SIGMET: dust" } && s.any { it.title == "SIGMET: turbulence" })
        val dust = s.first { it.title == "SIGMET: dust" }
        assertTrue(dust.text, dust.text.startsWith("Until 6:58 PM") || "SIGMET QUEBEC 1" in dust.text)
        val a = Overlays.airmets(read("airmets.json"), us)
        assertEquals("AIRMET: turbulence", a.first { "turbulence" in it.title }.title)
        assertTrue("4,000 to 18,000 ft" in a.first { "turbulence" in it.title }.text)
        assertTrue("freezing levels are lines for charts", a.none { it.shape == Shape.LINE })
    }

    @Test fun stations() {
        val m = Overlays.stations(read("metar.json"), us)
        val p = m.first { it.title.startsWith("Pittsburgh/Butler") }
        assertEquals("48°", p.label)
        assertEquals("Dew point 31°\nWind ESE 9 mph\nVisibility over 10 mi\nPressure 30.02 inHg\n6:56 PM", p.text)
    }

    @Test fun hurricanes() {
        val m = Overlays.storms(read("storms.json"), us)
        val f = m.first { "Franklin" in it.title }
        assertEquals("Tropical Storm Franklin", f.title)
        assertTrue(f.text, f.text.startsWith("52 mph winds"))
        assertEquals("Franklin", f.label)
        assertEquals("Category 4", Overlays.category(115))
        assertEquals("Category 1", Overlays.category(64))
        assertEquals("Category 5", Overlays.category(140))
        val cone = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Polygon","coordinates":[[[-80,25],[-79,25],[-79,26],[-80,25]]]},"properties":{"stormname":"Ida"}}]}"""
        assertEquals("Where Ida may go", Overlays.cone(cone).single().title)
        val point = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[-80,25]},"properties":{"stormname":"Ida","maxwind":100,"gust":120,"datelbl":"8 AM Wed","tcdvlp":"Major Hurricane","dvlbl":"M"}}]}"""
        assertEquals("Ida, 8 AM Wed" to "Category 3\n115 mph winds, gusts 138 mph", Overlays.trackPoints(point, us).single().let { it.title to it.text })
        val area = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Polygon","coordinates":[[[-80,25],[-79,25],[-79,26],[-80,25]]]},"properties":{"basin":"Atlantic","prob2day":"20%","risk2day":"Low","prob7day":"60%","risk7day":"Medium"}}]}"""
        assertEquals("60% chance of a tropical storm" to "Within 7 days; 20% within 2 days", Overlays.breeding(area).single().let { it.title to it.text })
    }

    @Test fun radarSites() {
        assertEquals(156, Sites.all.size)
        assertEquals("KPBZ", Sites.near(LatLon(40.44, -80.0))!!.id)
        assertNull(Sites.near(LatLon(48.0, 11.0)))
        assertEquals("Pittsburgh, PA", Sites.of("KPBZ")!!.name)
    }

    @Test fun nightIsWhereTheSunIsDown() {
        val night = Overlays.night(Instant.parse("2026-12-22T17:00:00Z")).single()
        assertTrue("noon in New York", Marks.at(listOf(night), LatLon(40.7, -74.0), 0.0).isEmpty())
        assertEquals("night in Tokyo", 1, Marks.at(listOf(night), LatLon(35.7, 139.7), 0.0).size)
        assertEquals("polar night", 1, Marks.at(listOf(night), LatLon(80.0, -74.0), 0.0).size)
        assertTrue("polar day", Marks.at(listOf(night), LatLon(-80.0, 100.0), 0.0).isEmpty())
    }

    @Test fun wind() {
        val w = WindField.parse(listOf(read("wind.json")))!!
        val (u, v) = w.at(LatLon(56.0, -10.0))!!
        assertEquals(14.79, u.toDouble(), 0.01)
        assertEquals(5.29, v.toDouble(), 0.01)
        val (between, _) = w.at(LatLon(56.0, -9.0))!!
        assertEquals((14.789844 + 15.289844) / 2, between.toDouble(), 0.01)
        assertNull(w.at(LatLon(56.0, 60.0)))
        // Steps grow with the area; over Greenwich it takes two questions.
        val near = WindField.urls(Viewport(LatLon(40.4, -80.0), 7.0, 400f, 800f), now)
        assertEquals(1, near.size)
        assertTrue(near[0], "ugrd10m%5B(2026-12-23T00:15:00Z)%5D" in near[0] && ":1:" in near[0])
        assertEquals(2, WindField.urls(Viewport(LatLon(51.0, 0.0), 5.0, 400f, 800f), now).size)
    }

    @Test fun onTheMap() {
        val text = Marks.geoJson(Overlays.warnings(read("warnings.json"), us) + Overlays.reports(read("reports.json"), us) + Overlays.fronts(read("fronts.txt"), us))
        val features = StateJson.parseToJsonElement(text).jsonObject["features"]!!.jsonArray.map { it.jsonObject }
        assertEquals(setOf("Polygon", "Point", "LineString"), features.map { it["geometry"]!!.jsonObject["type"]!!.jsonPrimitive.content }.toSet())
        val p = features.first { it["properties"]!!.jsonObject["color"]!!.jsonPrimitive.content == "#ff2d2d" }["properties"]!!.jsonObject
        assertEquals(setOf("color", "ink", "size", "fill", "dashed", "label", "icon", "rank"), p.keys)
        assertEquals("""{"type":"FeatureCollection","features":[]}""", Marks.geoJson(emptyList()))
    }

    @Test fun whatIsUnderTheFinger() {
        val square = Mark(Shape.AREA, listOf(listOf(LatLon(40.0, -80.0), LatLon(41.0, -80.0), LatLon(41.0, -79.0), LatLon(40.0, -79.0)), listOf(LatLon(40.4, -79.6), LatLon(40.6, -79.6), LatLon(40.6, -79.4), LatLon(40.4, -79.4))), 0, "square")
        val large = square.copy(rings = listOf(listOf(LatLon(30.0, -90.0), LatLon(50.0, -90.0), LatLon(50.0, -70.0), LatLon(30.0, -70.0))), title = "large")
        val dot = Mark(Shape.POINT, listOf(listOf(LatLon(40.2, -79.8))), 0, "dot")
        val line = Mark(Shape.LINE, listOf(listOf(LatLon(39.0, -79.5), LatLon(42.0, -79.5))), 0, "line")
        val all = listOf(large, square, line, dot)
        fun at(lat: Double, lon: Double) = Marks.at(all, LatLon(lat, lon), 3000.0).map { it.title }
        assertEquals(listOf("dot", "square", "large"), at(40.21, -79.8))
        assertEquals("through the hole", listOf("line", "large"), at(40.5, -79.51))
        assertEquals(listOf("large"), at(35.0, -80.0))
        assertFalse("dot" in at(40.3, -79.8))
    }
}
