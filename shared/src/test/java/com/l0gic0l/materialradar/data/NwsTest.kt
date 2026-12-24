package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NwsTest {
    private val alerts = Nws.parseAlerts(Fixtures.text("weather/alerts.json"))

    @Test fun readsTheWarnings() {
        assertEquals(6, alerts.size)
        val tornado = alerts.first { it.event == "Tornado Warning" }
        assertEquals(Severity.EXTREME, tornado.severity)
        assertEquals("NWS Norman OK", tornado.sender)
        assertEquals("Grady, OK; McClain, OK", tornado.area)
        assertEquals(Instant.parse("2026-12-23T00:30:00Z").epochSecond, tornado.until)
        assertTrue(tornado.instruction.startsWith("Move to an interior room"))
    }

    /** The bulletins are typed in lines of 69 letters; on a phone that reads as a ragged mess. */
    @Test fun linesAreJoinedIntoParagraphs() {
        val text = alerts.first { it.event == "Tornado Warning" }.instruction
        assertFalse(text, "building\naway" in text)
        assertTrue(text, "building away from windows" in text)
        assertEquals("One two.\n\n* Three four", Nws.reflow("One\ntwo.\n\n* Three\nfour"))
        assertEquals("One\n\nTwo", Nws.reflow("One\n\n\n\nTwo\n"))
        assertEquals("Locations include:\n- Pittsburgh\n- Butler", Nws.reflow("Locations include:\n- Pittsburgh\n- Butler"))
        assertEquals("Locations include:\n  * Pittsburgh\n  * Butler", Nws.reflow("Locations include:\n  * Pittsburgh\n  * Butler"))
    }

    @Test fun worstFirst() {
        val sorted = alerts.sortedWith(Alert.WORST_FIRST)
        assertEquals("Tornado Warning", sorted.first().event)
        assertTrue(sorted.zipWithNext().all { (a, b) -> a.severity <= b.severity })
    }

    @Test fun overAndCancelled() {
        val tornado = alerts.first { it.event == "Tornado Warning" }
        assertTrue(tornado.activeAt(Instant.parse("2026-12-23T00:10:00Z")))
        assertFalse(tornado.activeAt(Instant.parse("2026-12-23T00:30:01Z")))
        val cancelled = Nws.parseAlerts(Fixtures.text("weather/alerts.json").replace("\"messageType\":\"Alert\"", "\"messageType\":\"Cancel\""))
        assertTrue(cancelled.size < alerts.size)
    }

    @Test fun placeNames() {
        assertEquals("Pittsburgh" to "PA", Nws.parsePointName("""{"properties":{"relativeLocation":{"properties":{"city":"Pittsburgh","state":"PA"}}}}"""))
        assertEquals(null, Nws.parsePointName("""{"title":"Data Unavailable For Requested Point","status":404}"""))
    }
}
