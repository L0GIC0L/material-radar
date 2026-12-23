package com.l0gic0l.materialradar.work

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Air
import com.l0gic0l.materialradar.data.FakeWeb
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Store
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.ui.GADGETBRIDGE
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.ui.pretendApp
import java.io.ByteArrayInputStream
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What Gadgetbridge gets, read the way its receiver reads it: a whole number only counts if it is one. */
private fun JSONObject.whole(name: String): Int = get(name).let { it as? Int ?: throw AssertionError("$name is ${it::class.simpleName}: $it") }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GadgetWeatherTest {
    private val report = Report(home.at, Fixtures.pittsburgh)
    private fun json(place: Place = home, r: Report = report, at: Instant = Fixtures.recorded) = JSONObject(GadgetWeather.json(place, r, at).toString())

    @Test fun theWeatherNow() {
        val now = Fixtures.pittsburgh.now
        val w = json()
        assertEquals("Pittsburgh", w.getString("location"))
        assertEquals(now.time.toInt(), w.whole("timestamp"))
        // 8.1°, and most watches take away 273 without the .15.
        assertEquals(8 + 273, w.whole("currentTemp"))
        assertEquals(800, w.whole("currentConditionCode"))
        assertEquals("Clear", w.getString("currentCondition"))
        assertEquals(now.humidity, w.whole("currentHumidity"))
        assertEquals(now.wind * 3.6, w.getDouble("windSpeed"), 0.051)
        assertEquals(now.windFrom, w.whole("windDirection"))
        assertEquals(now.pressure, w.getDouble("pressure"), 0.051)
        assertEquals(now.cloud, w.whole("cloudCover"))
        assertEquals(now.visibility!!, w.getDouble("visibility"), 1.0)
        assertEquals(40.44, w.getDouble("latitude"), 1e-6)
        assertEquals(-80.0, w.getDouble("longitude"), 1e-6)
        assertEquals(0, w.whole("isCurrentLocation"))
        assertEquals(1, json(home.copy(id = Place.HERE)).whole("isCurrentLocation"))
    }

    @Test fun degreesAreRoundedAsTheAppRoundsThem() {
        fun sent(celsius: Double) = json(r = report.copy(forecast = Fixtures.pittsburgh.let { it.copy(now = it.now.copy(temp = celsius)) })).whole("currentTemp") - 273
        assertEquals(listOf(9, 8, 0, 0, -1, -12), listOf(8.5, 8.4, 0.4, -0.4, -0.6, -12.3).map(::sent))
    }

    /** Today has fields of its own, and the forecast starts tomorrow. */
    @Test fun today() {
        val today = Fixtures.pittsburgh.daysFrom(Fixtures.recorded, 1).single()
        val w = json()
        assertEquals(Math.round(today.high).toInt() + 273, w.whole("todayMaxTemp"))
        assertEquals(Math.round(today.low).toInt() + 273, w.whole("todayMinTemp"))
        assertEquals(today.sunrise.toInt(), w.whole("sunRise"))
        assertEquals(today.sunset.toInt(), w.whole("sunSet"))
    }

    @Test fun theDaysFromTomorrowOn() {
        val days = Fixtures.pittsburgh.daysFrom(Fixtures.recorded, 15).drop(1)
        val sent = json().getJSONArray("forecasts")
        assertEquals(14, sent.length())
        for ((i, d) in days.withIndex()) {
            val s = sent.getJSONObject(i)
            assertEquals(Math.round(d.high).toInt() + 273, s.whole("maxTemp"))
            assertEquals(Math.round(d.low).toInt() + 273, s.whole("minTemp"))
            assertEquals(d.chance, s.whole("precipProbability"))
            assertEquals(d.wind * 3.6, s.getDouble("windSpeed"), 0.051)
            assertEquals(d.sunrise.toInt(), s.whole("sunRise"))
            assertEquals(d.sunset.toInt(), s.whole("sunSet"))
        }
    }

    /** Some watches take the first hour for the one in progress without looking at its time. */
    @Test fun theHoursFromTheOneInProgressOn() {
        val hours = Fixtures.pittsburgh.hoursFrom(Fixtures.recorded)
        val sent = json().getJSONArray("hourly")
        assertTrue(sent.length() in 48..72)
        val first = sent.getJSONObject(0)
        assertTrue(first.whole("timestamp") <= Fixtures.recorded.epochSecond && first.whole("timestamp") + 3600 > Fixtures.recorded.epochSecond)
        for (i in 0 until sent.length()) {
            val s = sent.getJSONObject(i)
            val h = hours[i]
            assertEquals(h.time.toInt(), s.whole("timestamp"))
            assertEquals(Math.round(h.temp).toInt() + 273, s.whole("temp"))
            assertEquals(h.humidity, s.whole("humidity"))
            assertEquals(h.chance, s.whole("precipProbability"))
            assertEquals(h.wind * 3.6, s.getDouble("windSpeed"), 0.051)
            assertEquals(h.windFrom, s.whole("windDirection"))
        }
    }

    /** The chance stands for today, and rain that fell this morning is nothing to wait for. */
    @Test fun theChanceOfRainIsOfWhatIsLeftOfTheDay() {
        val f = Fixtures.forecast { h, d -> copy(chance = if (d == 1) 90 else if (h == 8) 80 else if (h == 18) 35 else 5) }
        assertEquals(80, json(r = Report(home.at, f), at = Fixtures.at(7)).whole("precipProbability"))
        assertEquals(35, json(r = Report(home.at, f), at = Fixtures.at(12)).whole("precipProbability"))
        assertEquals(5, json(r = Report(home.at, f), at = Fixtures.at(20)).whole("precipProbability"))
    }

    /** The codes OpenWeatherMap would give, for every one Open-Meteo has. */
    @Test fun conditions() {
        val codes = mapOf(
            0 to 800, 1 to 801, 2 to 802, 3 to 804, 45 to 741, 48 to 741, 51 to 300, 53 to 301, 55 to 302, 56 to 511, 57 to 511, 61 to 500, 63 to 501, 65 to 502, 66 to 511, 67 to 511,
            71 to 600, 73 to 601, 75 to 602, 77 to 600, 80 to 520, 81 to 521, 82 to 522, 85 to 620, 86 to 621, 95 to 201, 96 to 202, 99 to 202,
        )
        for ((wmo, owm) in codes) assertEquals("WMO $wmo", owm, GadgetWeather.condition(wmo))
    }

    /** Gadgetbridge takes 0 for polar night, and 24 hours of sun for polar day. */
    @Test fun whereTheSunDoesNotRiseOrSet() {
        val zone = ZoneId.of("Europe/Oslo")
        val tromso = Place("t", "Tromsø", at = LatLon(69.65, 18.96))
        fun sun(date: LocalDate): Pair<Int, Int> {
            val start = date.atStartOfDay(zone).toEpochSecond()
            val f = Fixtures.forecast().let { f -> f.copy(zone = zone.id, days = listOf(f.days[1].copy(time = start, sunrise = 0, sunset = 0)), hours = emptyList(), now = f.now.copy(time = start + 43200)) }
            val w = json(tromso, Report(tromso.at, f), Instant.ofEpochSecond(start + 43200))
            return w.whole("sunRise") to w.whole("sunSet")
        }
        assertEquals(0 to 0, sun(LocalDate.of(2026, 12, 22)))
        val june = LocalDate.of(2026, 6, 21).atStartOfDay(zone).toEpochSecond().toInt()
        assertEquals(june to june + 86400, sun(LocalDate.of(2026, 6, 21)))
    }

    /** About once a month the moon does not rise on a day, and a 0 would be shown as 1970. */
    @Test fun theMoonAlwaysHasATime() {
        val w = json()
        val all = listOf(w) + w.getJSONArray("forecasts").let { a -> (0 until a.length()).map(a::getJSONObject) }
        val midnight = Fixtures.recorded.atZone(Fixtures.zone).toLocalDate().atStartOfDay(Fixtures.zone).toEpochSecond()
        for ((i, d) in all.withIndex()) {
            for (name in listOf("moonRise", "moonSet")) assertTrue("$name on day $i", d.whole(name) - (midnight + i * 86400) in 0..(26 * 3600))
            assertTrue(d.whole("moonPhase") in 0..359)
        }
        // A day before full moon.
        assertTrue(all[0].whole("moonPhase") in 150..180)
    }

    /** The amounts and levels of the table in "Plume AQI: 2023 update". */
    @Test fun air() {
        fun air(pm25: Double? = null, pm10: Double? = null, ozone: Double? = null, no2: Double? = null) = Air(Fixtures.recorded.epochSecond, 60, 40, pm25, pm10, ozone, no2, 3.0, 250.0)
        fun sent(a: Air, at: Long = Fixtures.recorded.epochSecond) = json(r = report.copy(air = a, airAt = at)).optJSONObject("airQuality")
        val some = sent(air(5.0, 45.0, 160.0, 400.0))!!
        assertEquals(listOf(20, 50, 100, 150), listOf("pm25Aqi", "pm10Aqi", "o3Aqi", "no2Aqi").map(some::whole))
        assertEquals("The worst one counts", 150, some.whole("aqi"))
        assertEquals(listOf(5.0, 45.0, 160.0, 400.0, 3.0), listOf("pm25", "pm10", "o3", "no2", "so2").map(some::getDouble))
        assertEquals("In milligrams", 0.25, some.getDouble("co"), 1e-9)
        // In between it goes in a straight line, and so it does beyond the last level.
        assertEquals(35, sent(air(pm25 = 10.0))!!.whole("aqi"))
        assertEquals(250, sent(air(pm25 = 150.0))!!.whole("aqi"))
        assertEquals(361, sent(air(pm25 = 250.0))!!.whole("aqi"))
        assertEquals(0, sent(air(ozone = 0.0))!!.whole("aqi"))
        assertFalse("What is not known is left out", sent(air(pm25 = 10.0))!!.has("o3Aqi"))
        assertNull(sent(air()))
        assertNull("Too old to go by", sent(air(pm25 = 10.0), Fixtures.recorded.epochSecond - 7 * 3600))
    }

    @Test fun withoutAForecastThereIsNothingToSend() = assertNull(GadgetWeather.json(home, Report(home.at), Fixtures.recorded))
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GadgetsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val web = FakeWeb()
    private var time = Fixtures.recorded
    private val bridge = GADGETBRIDGE
    private val nightly = "$bridge.nightly"

    private suspend fun TestScope.weather(vararg to: String, places: List<Place> = listOf(home, away)): Weather {
        val weather = Weather(web, Store(folder.root), backgroundScope, StandardTestDispatcher(testScheduler)) { time }
        places.forEach(weather::addPlace)
        weather.setPrefs { copy(gadgets = to.toSet()) }
        weather.refreshAll()
        return weather
    }

    private fun TestScope.gadgets(weather: Weather) = Gadgets(context, weather, StandardTestDispatcher(testScheduler)) { time }
    private val sent get() = shadowOf(context).broadcastIntents.filter { it.action == GadgetWeather.ACTION }
    private fun places(i: Intent) = JSONArray(GZIPInputStream(ByteArrayInputStream(i.getByteArrayExtra("WeatherGz"))).readBytes().decodeToString()).let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("location") } }

    @Test fun findsTheAppsThatTakeIt() = runTest {
        val gadgets = gadgets(weather())
        assertEquals(emptyList<GadgetApp>(), gadgets.apps())
        pretendApp(nightly, "Gadgetbridge Nightly")
        pretendApp(bridge, "Gadgetbridge")
        pretendApp("com.example.other", "Something else", action = "com.example.OTHER")
        assertEquals(listOf(GadgetApp(bridge, "Gadgetbridge"), GadgetApp(nightly, "Gadgetbridge Nightly")), gadgets.apps())
    }

    @Test fun sendsAllPlacesToTheAppsThatWereSwitchedOnAndNoOther() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        pretendApp(nightly, "Gadgetbridge Nightly")
        assertEquals(listOf(GadgetApp(bridge, "Gadgetbridge")), gadgets(weather(bridge, "not.installed")).send())
        val i = sent.single()
        // Android delivers it to a sleeping app only if it is addressed.
        assertEquals(bridge, i.`package`)
        assertEquals(listOf("Pittsburgh", "New York"), places(i))
        // Versions before 0.87 know only this one.
        assertEquals("Pittsburgh", JSONObject(i.getStringExtra("WeatherJson")!!).getString("location"))
    }

    @Test fun nobodyGetsAnythingUnasked() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        assertEquals(emptyList<GadgetApp>(), gadgets(weather()).send())
        assertEquals(0, sent.size)
    }

    @Test fun theSameWeatherIsNotSentTwice() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        val weather = weather(bridge)
        val gadgets = gadgets(weather)
        gadgets.send()
        gadgets.send()
        assertEquals(1, sent.size)
        assertEquals("Unless it was asked for", 1, gadgets.send(force = true).size)
        assertEquals(2, sent.size)
        time += Duration.ofMinutes(30)
        weather.refreshAll()
        gadgets.send()
        assertEquals("New weather", 3, sent.size)
        weather.orderPlaces(listOf(away.id, home.id))
        gadgets.send()
        assertEquals("Another first place", 4, sent.size)
        assertEquals(listOf("New York", "Pittsburgh"), places(sent.last()))
        weather.setPrefs { copy(gadgets = emptySet()) }
        gadgets.send()
        weather.setPrefs { copy(gadgets = setOf(bridge)) }
        gadgets.send()
        assertEquals("Switched off and on again", 5, sent.size)
    }

    /** A place whose weather could not be loaded yet must not hold up the others. */
    @Test fun placesWithoutWeatherAreLeftOut() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        val weather = weather(bridge)
        weather.addPlace(Place("new", "Boise", at = LatLon(43.6, -116.2)))
        gadgets(weather).send()
        assertEquals(listOf("Pittsburgh", "New York"), places(sent.single()))
    }

    @Test fun withoutAnyWeatherNothingIsSent() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        assertEquals(emptyList<GadgetApp>(), gadgets(weather(bridge, places = emptyList())).send(force = true))
        assertEquals(0, sent.size)
    }

    /** Android takes no more than half a megabyte at once, for all apps together. */
    @Test fun manyPlacesStaySmall() = runTest {
        pretendApp(bridge, "Gadgetbridge")
        val many = (1..25).map { Place("p$it", "Place $it", at = LatLon(30.0 + it / 2.0, -90.0)) }
        gadgets(weather(bridge, places = many)).send()
        val i = sent.single()
        assertEquals(25, places(i).size)
        assertTrue(i.getByteArrayExtra("WeatherGz")!!.size + 2 * i.getStringExtra("WeatherJson")!!.length < 200_000)
    }
}
