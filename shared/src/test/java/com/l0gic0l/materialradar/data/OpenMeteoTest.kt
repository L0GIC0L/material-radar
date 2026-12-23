package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoTest {
    private val f = Fixtures.pittsburgh

    @Test fun readsTheRecordedForecast() {
        assertEquals("America/New_York", f.zone)
        assertEquals(8.1, f.now.temp, 1e-9)
        assertEquals(2.57, f.now.wind, 1e-9)
        assertEquals(17, f.days.size)
        assertEquals(17 * 24, f.hours.size)
        assertEquals(16, f.steps.size)
        assertEquals(15.2, f.days[1].high, 1e-9)
        assertEquals(LocalDate.of(2026, 12, 22), f.dateOf(f.days[1]))
    }

    @Test fun twoFullWeeksLieAhead() {
        val days = f.daysFrom(Fixtures.recorded, 14)
        assertEquals(14, days.size)
        assertEquals(LocalDate.of(2026, 12, 22), f.dateOf(days.first()))
        assertEquals(LocalDate.of(2027, 1, 4), f.dateOf(days.last()))
        for (d in days) assertTrue(d.low <= d.high)
    }

    @Test fun hoursStartWithTheOneInProgress() {
        val first = f.hoursFrom(Fixtures.recorded).first()
        assertTrue(first.time <= Fixtures.recorded.epochSecond && first.time + 3600 > Fixtures.recorded.epochSecond)
        assertEquals(24, f.hoursOf(f.days[3]).size)
        assertEquals(first.time - 86400, f.aDayBefore(Fixtures.recorded)!!.time)
    }

    /** Models without gusts, chances or visibility answer with nulls or leave the list out. */
    @Test fun missingValuesDoNotBreakIt() {
        val text = """{"timezone":"Europe/Berlin","utc_offset_seconds":3600,"current":{"time":1000,"temperature_2m":5,"weather_code":3},
            "hourly":{"time":[0,3600,7200],"temperature_2m":[1.0,2.0,null],"weather_code":[1,null,3],"wind_gusts_10m":[null,null,null]},
            "daily":{"time":[0],"temperature_2m_max":[4.0],"temperature_2m_min":[null],"weather_code":[2]}}"""
        val g = OpenMeteo.parseForecast(text, Instant.EPOCH)
        assertEquals(listOf(0L), g.hours.map { it.time })
        assertNull(g.hours[0].gust)
        assertNull(g.hours[0].chance)
        assertEquals(0, g.days.size)
        assertEquals(0, g.steps.size)
    }

    @Test fun nowComesFromTheForecastOnceTheMeasurementIsOld() {
        assertEquals(f.now, f.nowAt(Fixtures.recorded))
        val later = Fixtures.recorded.plusSeconds(6 * 3600)
        val now = f.nowAt(later)
        val hour = f.hoursFrom(later).first()
        assertEquals(hour.code, now.code)
        // Half way between two hours it is half way between their temperatures.
        val next = f.hoursFrom(later)[1]
        assertTrue(now.temp in minOf(hour.temp, next.temp)..maxOf(hour.temp, next.temp))
        assertEquals(later.epochSecond, now.time)
    }

    @Test fun afterTheEndOfTheForecastThereIsStillALastHour() {
        val late = Instant.ofEpochSecond(f.hours.last().time + 10 * 86400)
        assertEquals(0, f.hoursFrom(late).size)
        assertEquals(0, f.daysFrom(late, 14).size)
        assertEquals(f.hours.last().temp, f.nowAt(late).temp, 1e-9)
    }

    @Test fun placesAndUrls() {
        val places = OpenMeteo.parsePlaces(Fixtures.text("weather/places.json"))
        assertEquals(10, places.size)
        assertEquals("Portland", places[0].name)
        assertEquals("Oregon, United States", places[0].region)
        assertEquals("US", places[0].country)
        assertEquals("America/Los_Angeles", places[0].zone)
        assertEquals(10, places.map { it.id }.distinct().size)
        assertEquals(emptyList<Place>(), OpenMeteo.parsePlaces("""{"generationtime_ms":0.5}"""))
        val url = OpenMeteo.forecastUrl(LatLon(40.44061, -79.99589), ForecastModel.BEST)
        // Rounded, so that the service never learns the street.
        assertTrue(url, "latitude=40.44&longitude=-80.0" in url)
        assertTrue("models=" !in url)
        assertTrue("models=ecmwf_ifs025" in OpenMeteo.forecastUrl(LatLon(0.0, 0.0), ForecastModel.ECMWF))
        assertTrue("name=S%C3%A3o+Paulo" in OpenMeteo.searchUrl("São Paulo", "en"))
    }

    @Test fun airQuality() {
        val air = OpenMeteo.parseAir(Fixtures.text("weather/air.json"))
        assertEquals(68, air.us)
        assertEquals(40, air.eu)
        assertEquals(11.1, air.pm25!!, 1e-9)
        assertEquals(120, air.hours.size)
        // No pollen forecast outside Europe.
        assertTrue(air.pollen.isEmpty())
        assertEquals("Moderate", AirLevel.us(68).label)
        assertEquals("Good", AirLevel.us(50).label)
        assertEquals("Unhealthy for sensitive groups", AirLevel.us(101).label)
        assertEquals("Hazardous", AirLevel.us(400).label)
        assertEquals("Fair", AirLevel.eu(40).label)
    }

    @Test fun modelsSideBySide() {
        val text = """{"daily":{"time":[0,86400],"temperature_2m_max_ecmwf_ifs025":[10.0,11.0],"temperature_2m_max_gfs_seamless":[12.0,null],
            "temperature_2m_min_ecmwf_ifs025":[1.0,2.0],"temperature_2m_min_gfs_seamless":[3.0,null],"precipitation_sum_ecmwf_ifs025":[0.0,5.0],"precipitation_sum_gfs_seamless":[1.0,null]}}"""
        val runs = OpenMeteo.parseModels(text)
        assertEquals(listOf(ForecastModel.ECMWF, ForecastModel.GFS), runs.runs.map { it.model })
        assertEquals(listOf(10.0, 11.0), runs.runs[0].highs)
        assertEquals(listOf(12.0, null), runs.runs[1].highs)
        assertEquals(listOf(0L, 86400L), runs.days)
    }

    @Test fun theAirIsRatedAsPeopleKnowItThere() {
        val air = Air(0, us = 120, eu = 35, pm25 = null, pm10 = null, ozone = null, no2 = null, so2 = null, co = null)
        assertEquals(AirIndex(120, AirLevel.SENSITIVE, european = false), air.index("US"))
        assertEquals(AirIndex(35, AirLevel.FAIR, european = true), air.index("FR"))
        assertEquals("better the other scale than none", AirIndex(120, AirLevel.SENSITIVE, european = false), air.copy(eu = null).index("FR"))
        assertNull(air.copy(us = null).index("US"))
    }
}
