package com.l0gic0l.materialradar.ui.weather

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.ForecastModel
import com.l0gic0l.materialradar.data.ModelRun
import com.l0gic0l.materialradar.data.ModelRuns
import com.l0gic0l.materialradar.data.Severity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CardWordsTest {
    private val days = List(6) { 1000L + it }
    private fun name(day: Long) = listOf("today", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[(day - 1000).toInt()]
    private fun runs(vararg highs: List<Double?>) = ModelRuns(days, highs.mapIndexed { i, h -> ModelRun(ForecastModel.entries[i + 1], h, h, h) })

    @Test fun sayHowFarTheModelsAgree() {
        val a = listOf<Double?>(5.0, 6.0, 7.0, 8.0, 9.0, 10.0)
        assertEquals("They agree on all 6 days", ModelWords.agreement(runs(a, a.map { it!! + 2 }), ::name))
        assertEquals("They agree through Thursday, then drift apart", ModelWords.agreement(runs(a, listOf(5.0, 6.5, 8.0, 14.0, 9.0, 10.0)), ::name))
        assertEquals("They agree for today, then drift apart", ModelWords.agreement(runs(a, listOf(5.0, 12.0, 8.0, 14.0, 9.0, 10.0)), ::name))
        assertEquals("They disagree from the start", ModelWords.agreement(runs(a, listOf(15.0, 12.0, 8.0, 14.0, 9.0, 10.0)), ::name))
        // One that ends early has no say about what follows, and one alone agrees with nobody.
        assertEquals("They agree on all 3 days", ModelWords.agreement(runs(a, listOf(5.0, 6.0, 7.0, null, null, null)), ::name))
        assertEquals("", ModelWords.agreement(runs(a), ::name))
    }

    @Test fun sayHowLongAnAlertLasts() {
        val zone = ZoneId.of("America/New_York")
        val now = Fixtures.recorded
        fun alert(from: String, until: String) = Alert("a", "Winter Storm Warning", Severity.SEVERE, "", "", "", "", "NWS Pittsburgh PA", Instant.parse(from).epochSecond, Instant.parse(until).epochSecond, false)
        assertEquals("Until 11:00 PM", AlertWords.span(alert("2026-12-22T20:00:00Z", "2026-12-23T04:00:00Z"), now, zone, Fixtures.us))
        assertEquals("Until Wed 7:00 AM", AlertWords.span(alert("2026-12-22T20:00:00Z", "2026-12-23T12:00:00Z"), now, zone, Fixtures.us))
        assertEquals("From Thu 7:00 AM to Fri 1:00 AM", AlertWords.span(alert("2026-12-24T12:00:00Z", "2026-12-25T06:00:00Z"), now, zone, Fixtures.us))
        assertEquals("From 10:00 PM to Wed 1:00 AM", AlertWords.span(alert("2026-12-23T03:00:00Z", "2026-12-23T06:00:00Z"), now, zone, Fixtures.us))
    }

    /** The weather service breaks its lines after 69 letters; a screen has other widths. */
    @Test fun bulletinsFlow() {
        assertEquals("* WHAT...Heavy snow expected. Total snow\u00a0accumulations of 5 to 8 inches.\n\n* WHERE...Portions of western Pennsylvania.".replace('\u00a0', ' '),
            AlertWords.flow("* WHAT...Heavy snow expected. Total snow\naccumulations of 5 to 8 inches.\n\n* WHERE...Portions of western\nPennsylvania."))
        assertEquals("One\n\nTwo", AlertWords.flow("One\n\n\n\nTwo\n"))
        assertEquals("Locations include:\n- Pittsburgh\n- Butler", AlertWords.flow("Locations include:\n- Pittsburgh\n- Butler"))
    }

    @Test fun sayWhatTheSunDoes() {
        val zone = ZoneId.of("America/New_York")
        val at = LatLon(40.44, -80.0)
        val date = LocalDate.of(2026, 12, 22)
        fun title(hour: Int, minute: Int) = SunWords.title(date, at, zone, date.atTime(hour, minute).atZone(zone), Fixtures.us)
        assertEquals("Sunrise in 1 h 40 min", title(6, 0))
        assertEquals("Sunset in 57 min", title(16, 0))
        assertEquals("Sunrise at 7:40 AM", title(20, 0))
        assertEquals("9 h 17 min of daylight, the same as yesterday", SunWords.daylight(date, at, zone))
        assertEquals("The sun does not set today", SunWords.title(LocalDate.of(2026, 6, 21), LatLon(78.2, 15.6), ZoneId.of("Arctic/Longyearbyen"), LocalDate.of(2026, 6, 21).atTime(12, 0).atZone(ZoneId.of("Arctic/Longyearbyen")), Fixtures.us))
        assertEquals("The sun does not rise today", SunWords.title(date, LatLon(78.2, 15.6), ZoneId.of("Arctic/Longyearbyen"), date.atTime(12, 0).atZone(ZoneId.of("Arctic/Longyearbyen")), Fixtures.us))
    }
}
