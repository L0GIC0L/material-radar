package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.ui.StandInLocator
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Answers from the recorded files, and fails where told to. */
class FakeWeb : Web {
    val asked = ConcurrentLinkedQueue<String>()
    val down = mutableMapOf<String, IOException>()
    var forecast = Fixtures.text("weather/forecast.json")

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        asked += url
        delay(100)
        down.entries.firstOrNull { it.key in url }?.let { throw it.value }
        return when {
            "air-quality" in url -> Fixtures.text("weather/air.json")
            "geocoding" in url -> Fixtures.text("weather/places.json")
            "alerts/active" in url -> Fixtures.text("weather/alerts.json")
            "/points/" in url -> """{"properties":{"relativeLocation":{"properties":{"city":"Pittsburgh","state":"PA"}}}}"""
            "v1/forecast" in url -> forecast
            else -> throw WebError(404)
        }.encodeToByteArray()
    }

    fun count(part: String) = asked.count { part in it }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherTest {
    @get:Rule val folder = TemporaryFolder()
    private val web = FakeWeb()
    private var time = Fixtures.recorded
    private val pittsburgh = Place("om1", "Pittsburgh", "Pennsylvania", LatLon(40.44, -80.0), "US")
    private val berlin = Place("om2", "Berlin", "Germany", LatLon(52.52, 13.41), "DE")

    private fun TestScope.weather(dir: File = folder.root) = Weather(web, Store(dir), backgroundScope, StandardTestDispatcher(testScheduler)) { time }

    @Test fun fetchesEverythingAndKeepsIt() = runTest {
        val weather = weather()
        weather.addPlace(pittsburgh)
        weather.refresh(pittsburgh)
        val report = weather.reports.value.getValue("om1")
        assertEquals(8.1, report.forecast!!.now.temp, 1e-9)
        assertEquals(68, report.air!!.us)
        // Those that are over are not shown again.
        assertTrue(report.alerts.isNotEmpty() && report.alerts.all { it.activeAt(time) })
        advanceUntilIdle()
        weather.flush()

        // The next start shows it without the network.
        web.down["http"] = IOException()
        val again = weather()
        assertEquals(listOf(pittsburgh), again.state.value.places)
        assertEquals("om1", again.state.value.selected)
        assertEquals(report, again.reports.value["om1"])
    }

    @Test fun oneServiceDownDoesNotTakeTheOthersAlong() = runTest {
        val weather = weather()
        weather.refresh(pittsburgh)
        web.down["air-quality"] = WebError(500)
        web.down["alerts"] = IOException("no route")
        web.forecast = web.forecast.replace("\"temperature_2m\":8.1", "\"temperature_2m\":9.5")
        time = time.plusSeconds(2 * 3600)
        weather.refresh(pittsburgh)
        val report = weather.reports.value.getValue("om1")
        assertEquals(9.5, report.forecast!!.now.temp, 1e-9)
        assertEquals(68, report.air!!.us)
        assertNull(weather.status.value["om1"]?.problem)
        // Warnings that could not be renewed stay until they are over, and it is said how old they are.
        assertEquals(Fixtures.recorded.epochSecond, report.alertsAt)
    }

    @Test fun withoutANetworkTheOldForecastStays() = runTest {
        val weather = weather()
        weather.refresh(pittsburgh)
        web.down["http"] = IOException("offline")
        time = time.plusSeconds(3600)
        weather.refresh(pittsburgh)
        assertNotNull(weather.reports.value.getValue("om1").forecast)
        assertEquals(Problem.OFFLINE, weather.status.value.getValue("om1").problem)
        web.down.clear()
        web.down["v1/forecast"] = WebError(429)
        weather.refresh(pittsburgh)
        assertEquals(Problem.BUSY, weather.status.value.getValue("om1").problem)
        web.down.clear()
        weather.refresh(pittsburgh)
        assertNull(weather.status.value.getValue("om1").problem)
        assertFalse(weather.status.value.getValue("om1").loading)
    }

    @Test fun anotherModelIsAskedAtOnce() = runTest {
        val weather = weather()
        weather.addPlace(pittsburgh)
        weather.refresh(pittsburgh)
        weather.setPrefs { copy(model = ForecastModel.ECMWF) }
        web.down["v1/forecast"] = IOException("offline")
        weather.refresh(pittsburgh)
        assertEquals("what it knows stays", ForecastModel.BEST, weather.reports.value.getValue("om1").model)
        web.down.clear()
        weather.refresh(pittsburgh)
        assertEquals(ForecastModel.ECMWF, weather.reports.value.getValue("om1").model)
        val asked = web.count("v1/forecast")
        weather.refresh(pittsburgh)
        assertEquals(asked, web.count("v1/forecast"))
    }

    @Test fun freshDataIsNotFetchedAgain() = runTest {
        val weather = weather()
        weather.refresh(pittsburgh)
        time = time.plusSeconds(60)
        weather.refresh(pittsburgh)
        assertEquals(1, web.count("v1/forecast"))
        time = time.plusSeconds(3 * 60)
        weather.refresh(pittsburgh)
        assertEquals("warnings age faster than forecasts", 1 to 2, web.count("v1/forecast") to web.count("alerts"))
        weather.refresh(pittsburgh, force = true)
        assertEquals(2, web.count("v1/forecast"))
        // Pulling again and again does not hammer the service.
        weather.refresh(pittsburgh, force = true)
        assertEquals(2, web.count("v1/forecast"))
        // A clock that was set back must not freeze the forecast.
        time = time.minusSeconds(86400)
        weather.refresh(pittsburgh)
        assertEquals(3, web.count("v1/forecast"))
    }

    @Test fun twoAtOnceFetchOnce() = runTest {
        val weather = weather()
        repeat(3) { launch { weather.refresh(pittsburgh) } }
        advanceUntilIdle()
        assertEquals(1, web.count("v1/forecast"))
    }

    @Test fun onlyThePlacesItCoversAreSentToTheWeatherService() = runTest {
        val weather = weather()
        weather.refresh(berlin)
        assertEquals(0, web.count("weather.gov"))
        assertEquals(emptyList<Alert>(), weather.reports.value.getValue("om2").alerts)
    }

    @Test fun placesComeAndGo() = runTest {
        val weather = weather()
        weather.addPlace(pittsburgh)
        weather.addPlace(berlin)
        weather.addPlace(pittsburgh)
        assertEquals(listOf("om1", "om2"), weather.state.value.places.map { it.id })
        assertEquals("the one added last is shown", "om1", weather.state.value.selected)
        weather.refresh(berlin)
        weather.orderPlaces(listOf("om2", "om1"))
        assertEquals(listOf("om2", "om1"), weather.state.value.places.map { it.id })
        weather.select("om2")
        weather.removePlace("om2")
        assertEquals("om1", weather.state.value.selected)
        assertNull(weather.reports.value["om2"])
        advanceUntilIdle()
        weather.flush()
        assertFalse(File(folder.root, "weather/om2.json").exists())
        weather.removePlace("om1")
        assertNull(weather.state.value.selected)
    }

    @Test fun hereComesFirst() = runTest {
        val weather = weather()
        weather.addPlace(berlin)
        weather.setHere(Place(Place.HERE, "Pittsburgh", at = LatLon(40.44, -80.0)))
        assertEquals(listOf(Place.HERE, "om2"), weather.state.value.pages.map { it.id })
        weather.refresh(weather.state.value.here!!)
        // A step across the street changes nothing; another town needs another forecast.
        weather.setHere(Place(Place.HERE, "Pittsburgh", at = LatLon(40.45, -80.0)))
        assertNotNull(weather.reports.value[Place.HERE])
        weather.setHere(Place(Place.HERE, "Erie", at = LatLon(42.13, -80.09)))
        assertNull(weather.reports.value[Place.HERE])
        weather.forgetHere()
        assertEquals(listOf("om2"), weather.state.value.pages.map { it.id })
    }

    @Test fun aBrokenFileStartsFresh() = runTest {
        File(folder.root, "state.json").writeText("{\"prefs\":{\"days\":")
        File(folder.root, "weather").mkdirs()
        File(folder.root, "weather/om1.json").writeText("nonsense")
        val weather = weather()
        assertEquals(AppState(), weather.state.value)
        assertEquals(emptyMap<String, Report>(), weather.reports.value)
        weather.setPrefs { copy(days = 7) }
        weather.flush()
        assertEquals(7, weather().state.value.prefs.days)
    }

    @Test fun searches() = runTest {
        val weather = weather()
        assertEquals(10, weather.search("Portland").size)
        assertEquals(0, weather.search(" ").size)
        assertEquals(1, web.asked.size)
    }

    @Test fun backupsBringEverythingBack() = runTest {
        val weather = weather()
        weather.addPlace(berlin)
        weather.setPrefs { copy(days = 10) }
        val text = weather.backup()
        val other = weather(folder.newFolder())
        assertTrue(other.restore(text))
        assertEquals(weather.state.value.places to 10, other.state.value.places to other.state.value.prefs.days)
        assertFalse(other.restore("not a backup"))
        assertFalse(other.restore("{\"a\":1}"))
        assertEquals(10, other.state.value.prefs.days)
    }

    @Test
    fun coordinatesAreFoundLikeNames() = runTest {
        val w = weather()
        val found = w.search(" 40.44, -79.99 ")
        assertEquals(listOf("Pittsburgh"), found.map { it.name })
        assertEquals(LatLon(40.44, -79.99), found.single().at)
        // A ZIP code is a name like any other, and a latitude ends at the pole.
        assertEquals(emptyList<Place>(), w.search("95.0, 10.0").filter { it.at.lat > 90 })
        assertTrue(w.search("15222").isNotEmpty())
    }

    @Test
    fun whatWasRemovedGoesBackWhereItWas() = runTest {
        val w = weather()
        val places = listOf("a", "b", "c").map { Place(it, it, "", LatLon(40.0 + it[0].code / 100.0, -80.0)) }
        places.forEach(w::addPlace)
        w.select("b")
        w.removePlace("b")
        assertEquals("c", w.state.value.selected)
        w.putBack(places[1], 1, chosen = true)
        assertEquals(listOf("a", "b", "c"), w.state.value.places.map { it.id })
        assertEquals("b", w.state.value.selected)
    }

    @Test fun thePlaceOfThePhoneMovesAlongWithIt() = runTest {
        val weather = weather()
        val phone = StandInLocator(at = LatLon(40.4406, -79.9959))
        weather.follow(phone)
        assertEquals("a phone nobody wants to follow is not even looked for", 0, phone.asked)

        weather.setHere(berlin.copy(id = Place.HERE))
        weather.refresh(weather.state.value.here!!)
        assertNotNull(weather.reports.value[Place.HERE])
        weather.follow(phone)
        assertEquals("Pittsburgh", weather.state.value.here!!.name)
        assertEquals(Place.HERE, weather.state.value.here!!.id)
        assertNull("the weather of Berlin is not that of Pittsburgh", weather.reports.value[Place.HERE])

        web.asked.clear()
        phone.at = LatLon(40.4500, -79.9959)
        weather.follow(phone)
        assertEquals("a walk of a kilometer changes nothing", 40.4406, weather.state.value.here!!.at.lat, 1e-9)
        phone.at = null
        weather.follow(phone)
        assertEquals("nor does a phone that cannot be found", "Pittsburgh", weather.state.value.here!!.name)
        assertEquals(0, web.asked.size)
    }

    @Test fun aPlaceIsNotSavedTwice() = runTest {
        val weather = weather()
        weather.setHere(berlin.copy(id = Place.HERE))
        weather.addPlace(pittsburgh)
        weather.addPlace(weather.state.value.here!!)
        assertEquals(listOf(pittsburgh), weather.state.value.places)
        assertEquals("it is only chosen", Place.HERE, weather.state.value.current?.id)
    }
}
