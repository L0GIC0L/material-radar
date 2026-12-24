package com.l0gic0l.materialradar.work

import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.Severity
import com.l0gic0l.materialradar.data.UiPrefs
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticesTest {
    private val pittsburgh = Place("pit", "Pittsburgh", at = LatLon(40.44, -80.0))
    private val erie = Place("eri", "Erie", at = LatLon(42.13, -80.09))
    private var sent = Sent()

    private fun alert(event: String, severity: Severity, key: String = event, from: Instant = Fixtures.at(11), until: Instant = Fixtures.at(18)) =
        Alert("id $event", event, severity, "", "What it says.", "What to do.", "", "", from.epochSecond, until.epochSecond, key = key)

    private val tornado = alert("Tornado Warning", Severity.EXTREME, "TO 1")
    private val storm = alert("Severe Thunderstorm Warning", Severity.SEVERE, "SV 1")
    private val wind = alert("Wind Advisory", Severity.MODERATE, "WI 1")

    /** One look, which remembers what it told. */
    private fun look(prefs: UiPrefs, at: Instant = Fixtures.at(12), forecast: Forecast? = null, places: List<Place> = listOf(pittsburgh, erie), alerts: Map<Place, List<Alert>> = emptyMap()): Due {
        val reports = places.associate { it.id to Report(it.at, forecast?.copy(fetchedAt = at.epochSecond - 60), alerts = alerts[it].orEmpty(), alertsAt = at.epochSecond) }
        return Notices.due(AppState(prefs, places), reports, sent, at.atZone(Fixtures.zone), Fixtures.us).also { sent = it.sent }
    }

    private fun Due.titles() = notices.map { it.title }

    private val severe = UiPrefs(alertLevel = AlertLevel.SEVERE)
    private val rainy = Fixtures.forecast(List(12) { if (it in 3..8) 1.0 else 0.0 })

    @Test fun nothingUnlessAskedFor() {
        val due = look(UiPrefs(), Fixtures.at(12), rainy, alerts = mapOf(pittsburgh to listOf(tornado, storm, wind)))
        assertEquals(emptyList<Notice>(), due.notices)
    }

    @Test fun warningsByLevel() {
        val alerts = mapOf(pittsburgh to listOf(tornado, storm, wind))
        fun told(level: AlertLevel): List<String> { sent = Sent(); return look(UiPrefs(alertLevel = level), alerts = alerts).titles() }
        assertEquals(emptyList<String>(), told(AlertLevel.OFF))
        assertEquals(listOf("Tornado Warning"), told(AlertLevel.EXTREME))
        assertEquals(listOf("Tornado Warning", "Severe Thunderstorm Warning"), told(AlertLevel.SEVERE))
        assertEquals(listOf("Tornado Warning", "Severe Thunderstorm Warning", "Wind Advisory"), told(AlertLevel.ALL))
    }

    @Test fun aWarningSaysWhereAndUntilWhen() {
        val n = look(severe, alerts = mapOf(pittsburgh to listOf(tornado, storm))).notices
        assertEquals("Pittsburgh, until 6:00 PM", n[0].text)
        assertEquals("What to do.\n\nWhat it says.", n[0].more)
        assertEquals("pit", n[0].place)
        assertEquals(Fixtures.at(18).epochSecond, n[0].until)
        assertEquals(listOf(Channel.EXTREME, Channel.WARNING), n.map { it.channel })
        // One that has not begun yet.
        sent = Sent()
        val later = look(severe, alerts = mapOf(pittsburgh to listOf(storm.copy(from = Fixtures.at(15).epochSecond)))).notices.single()
        assertEquals("Pittsburgh, from 3:00 PM to 6:00 PM", later.text)
    }

    /** The Weather Service sends a warning again and again while it lasts, each time under a new number. */
    @Test fun aWarningIsToldOnce() {
        assertEquals(1, look(severe, alerts = mapOf(pittsburgh to listOf(storm))).notices.size)
        assertEquals(0, look(severe, Fixtures.at(12, 15), alerts = mapOf(pittsburgh to listOf(storm.copy(id = "another", until = storm.until + 900)))).notices.size)
        // Another storm is another warning.
        assertEquals(1, look(severe, Fixtures.at(12, 30), alerts = mapOf(pittsburgh to listOf(storm, storm.copy(id = "third", key = "SV 2")))).notices.size)
    }

    @Test fun aWarningThatGetsWorseIsToldAgain() {
        look(severe, alerts = mapOf(pittsburgh to listOf(storm)))
        val worse = look(severe, Fixtures.at(12, 15), alerts = mapOf(pittsburgh to listOf(storm.copy(severity = Severity.EXTREME)))).notices.single()
        assertEquals(Channel.EXTREME, worse.channel)
        // And not again as it calms down.
        assertEquals(0, look(severe, Fixtures.at(12, 30), alerts = mapOf(pittsburgh to listOf(storm))).notices.size)
        assertEquals(0, look(severe, Fixtures.at(12, 45), alerts = mapOf(pittsburgh to listOf(storm.copy(severity = Severity.EXTREME)))).notices.size)
    }

    @Test fun oneNoticeForAWarningOverSeveralPlaces() {
        val n = look(severe, alerts = mapOf(pittsburgh to listOf(storm), erie to listOf(storm))).notices.single()
        assertEquals("Pittsburgh and Erie, until 6:00 PM", n.text)
        // It reaches a second place later.
        sent = Sent()
        look(severe, alerts = mapOf(pittsburgh to listOf(storm)))
        val next = look(severe, Fixtures.at(12, 15), alerts = mapOf(pittsburgh to listOf(storm), erie to listOf(storm))).notices.single()
        assertEquals("Pittsburgh and Erie, until 6:00 PM", next.text)
        assertEquals("eri", next.place)
    }

    @Test fun aWarningThatIsCalledOffGoes() {
        val tag = look(severe, alerts = mapOf(pittsburgh to listOf(storm), erie to listOf(storm))).notices.single().tag
        assertEquals(emptySet<String>(), look(severe, Fixtures.at(12, 15), alerts = mapOf(erie to listOf(storm))).over)
        assertEquals(setOf(tag), look(severe, Fixtures.at(12, 30)).over)
        assertEquals(emptySet<String>(), look(severe, Fixtures.at(12, 45)).over)
    }

    @Test fun whatIsLongOverIsForgotten() {
        look(severe, alerts = mapOf(pittsburgh to listOf(storm)))
        assertEquals(1, sent.warnings.size)
        look(severe, Fixtures.at(19), alerts = mapOf(pittsburgh to listOf(storm)))
        assertEquals(0, sent.warnings.size)
    }

    @Test fun atNightOnlyTheExtremeRings() {
        val night = severe.copy(alertLevel = AlertLevel.ALL, quietFrom = 22 * 60, quietTo = 7 * 60)
        val alerts = mapOf(pittsburgh to listOf(tornado, storm).map { it.copy(until = Fixtures.at(23).epochSecond) })
        assertEquals(listOf(false, true), look(night, Fixtures.at(22, 30), alerts = alerts).notices.map { it.quiet })
        sent = Sent()
        assertEquals(listOf(false, false), look(night.copy(quiet = false), Fixtures.at(22, 30), alerts = alerts).notices.map { it.quiet })
    }

    @Test fun quietHours() {
        fun quiet(from: Int, to: Int, hour: Int, minute: Int = 0) = Notices.isQuiet(UiPrefs(quietFrom = from * 60, quietTo = to * 60), Fixtures.at(hour, minute).atZone(Fixtures.zone))
        assertEquals(listOf(false, true, true, true, false), listOf(21 to 59, 22 to 0, 3 to 0, 6 to 59, 7 to 0).map { (h, m) -> quiet(22, 7, h, m) })
        assertEquals(listOf(false, true, false), listOf(12, 13, 15).map { quiet(13, 15, it) })
        assertFalse("From seven to seven is no time at all", quiet(7, 7, 7))
    }

    @Test fun rainSoon() {
        val prefs = UiPrefs(rainSoon = true)
        val n = look(prefs, Fixtures.at(12), rainy).notices.single()
        assertEquals("Rain starts in about 45 min", n.title)
        assertEquals("Pittsburgh", n.text)
        assertEquals("pit", n.place)
        // It is gone once the rain is there.
        assertEquals(Fixtures.at(12, 45).epochSecond + 900, n.until)
        assertEquals(0, look(prefs, Fixtures.at(12, 15), rainy).notices.size)
        // It rains already.
        sent = Sent()
        assertEquals(0, look(prefs, Fixtures.at(13), rainy).notices.size)
    }

    @Test fun rainThatIsFarOffCanWait() {
        val later = Fixtures.forecast(List(12) { if (it >= 6) 1.0 else 0.0 })
        val prefs = UiPrefs(rainSoon = true)
        assertEquals(0, look(prefs, Fixtures.at(12), later).notices.size)
        assertEquals(listOf("Rain starts in about 1 h"), look(prefs, Fixtures.at(12, 30), later).titles())
    }

    @Test fun theNextShowerIsToldAgainButNotEveryDrop() {
        val prefs = UiPrefs(rainSoon = true)
        fun from(hour: Int, minute: Int = 0) = Fixtures.forecast(List(8) { if (it >= 2) 1.0 else 0.0 }, Fixtures.at(hour, minute))
        assertEquals(1, look(prefs, Fixtures.at(12), from(12)).notices.size)
        assertEquals(0, look(prefs, Fixtures.at(13), from(13)).notices.size)
        assertEquals(1, look(prefs, Fixtures.at(14), from(14)).notices.size)
    }

    @Test fun rainLetsSleepersSleep() {
        val prefs = UiPrefs(rainSoon = true)
        val night = Fixtures.forecast(List(8) { if (it >= 2) 1.0 else 0.0 }, Fixtures.at(23))
        assertEquals(0, look(prefs, Fixtures.at(23), night).notices.size)
        assertEquals(1, look(prefs.copy(quiet = false), Fixtures.at(23), night).notices.size)
    }

    /** What was fetched long ago says nothing about the next hour. */
    @Test fun rainNeedsAFreshForecast() {
        val prefs = UiPrefs(rainSoon = true)
        val t = Fixtures.at(12)
        val old = Report(pittsburgh.at, rainy.copy(fetchedAt = t.epochSecond - 3 * 3600))
        assertEquals(0, Notices.due(AppState(prefs, listOf(pittsburgh)), mapOf("pit" to old), sent, t.atZone(Fixtures.zone), Fixtures.us).notices.size)
    }

    @Test fun theBriefingComesOnceADay() {
        val prefs = UiPrefs(briefing = true, briefingAt = 7 * 60)
        val f = Fixtures.forecast { h, _ -> copy(temp = 10.0 + h / 2) }
        assertEquals(0, look(prefs, Fixtures.at(6, 59), f).notices.size)
        val n = look(prefs, Fixtures.at(7, 10), f).notices.single()
        assertEquals("Pittsburgh today: 70° / 50°", n.title)
        assertEquals("Mostly sunny with a high of 70°.", n.text)
        assertEquals(Channel.BRIEFING, n.channel)
        assertEquals(0, look(prefs, Fixtures.at(7, 25), f).notices.size)
        assertEquals(1, look(prefs, Fixtures.at(7, 5).plus(Duration.ofDays(1)), f).notices.size)
    }

    @Test fun aBriefingThatIsFarTooLateIsLeftOut() {
        val prefs = UiPrefs(briefing = true, briefingAt = 7 * 60)
        assertEquals(1, look(prefs, Fixtures.at(10, 30), Fixtures.forecast()).notices.size)
        sent = Sent()
        assertEquals(0, look(prefs, Fixtures.at(11, 30), Fixtures.forecast()).notices.size)
    }

    @Test fun inTheEveningTheBriefingIsAboutTomorrow() {
        val prefs = UiPrefs(briefing = true, briefingAt = 20 * 60)
        val f = Fixtures.forecast { _, d -> copy(temp = 20.0 + 5 * d) }
        assertEquals("Pittsburgh tomorrow: 77° / 77°", look(prefs, Fixtures.at(20), f).notices.single().title)
    }

    @Test fun theBriefingNamesTheWarnings() {
        val prefs = UiPrefs(briefing = true, briefingAt = 7 * 60)
        val n = look(prefs, Fixtures.at(7), Fixtures.forecast(), alerts = mapOf(pittsburgh to listOf(wind.copy(from = Fixtures.at(6).epochSecond)))).notices.single()
        assertEquals("Mostly sunny with a high of 68°.", n.text)
        assertEquals("Mostly sunny with a high of 68°.\nWind Advisory, until 6:00 PM", n.more)
    }

    /** The recording: a tornado warning, storms, a flood and snow, none of them with a number the app could keep. */
    @Test fun theRealThing() {
        val alerts = Nws.parseAlerts(Fixtures.text("weather/alerts.json"))
        assertEquals("KOUN.TO.W.0118", alerts.first { it.event == "Tornado Warning" }.key)
        assertEquals(alerts.size, alerts.map { it.key }.toSet().size)
        val statement = alerts.first { it.event == "Special Weather Statement" }
        assertEquals(statement.id, statement.key)
    }

    @Test fun withoutPlacesThereIsNothingToSay() {
        val due = look(UiPrefs(alertLevel = AlertLevel.ALL, rainSoon = true, briefing = true, briefingAt = 12 * 60), places = emptyList())
        assertTrue(due.notices.isEmpty())
        assertNull(due.notices.firstOrNull())
    }
}
