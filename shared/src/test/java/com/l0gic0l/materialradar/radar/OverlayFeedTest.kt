package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.Web
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverlayFeedTest {
    private val asked = mutableListOf<String>()
    private var offline = false
    private val web = object : Web {
        override suspend fun bytes(url: String, maxAge: Int): ByteArray {
            asked += url
            delay(100)
            if (offline) throw IOException()
            val file = when { "sbw" in url -> "warnings.json"; "spcwatch" in url -> "watches.json"; "nexrad_attr" in url -> "cells.json"; "metar" in url -> "metar.json"; "erddap" in url -> "wind.json"; "2.5_day" in url -> "quakes.json"; "lsr" in url -> "reports.json"; else -> throw IOException() }
            return OverlayFeedTest::class.java.getResource("/overlays/$file")!!.readBytes()
        }
    }
    private val start = Instant.parse("2026-12-23T00:15:00Z").epochSecond
    private val units = Units.forLocale(Locale.US, false)
    private val view = Viewport(LatLon(40.44, -80.0), 7.0, 400f, 800f)

    private fun TestScope.feed(vararg overlays: Overlay) = OverlayFeed(web, backgroundScope, StandardTestDispatcher(testScheduler)) { start + testScheduler.currentTime / 1000 }.also {
        it.configure(overlays.toSet(), units, ZoneId.of("UTC"), null)
        it.look(view)
        it.active(true)
    }
    private fun TestScope.wait(seconds: Int) { advanceTimeBy(seconds * 1000L); runCurrent() }
    private fun count(part: String) = asked.count { part in it }

    @Test fun loadsWhatIsOnAndKeepsItFresh() = runTest {
        val feed = feed(Overlay.WARNINGS, Overlay.QUAKES)
        wait(1)
        assertEquals(setOf(Overlay.WARNINGS, Overlay.QUAKES), feed.state.value.marks.keys)
        assertEquals(1, count("sbw"))
        wait(130)
        assertEquals(3, count("sbw"))
        assertEquals("quakes are asked for every five minutes", 1, count("2.5_day"))
    }

    @Test fun whatIsTurnedOffGoesAway() = runTest {
        val feed = feed(Overlay.WARNINGS, Overlay.QUAKES)
        wait(1)
        feed.configure(setOf(Overlay.QUAKES), units, ZoneId.of("UTC"), null)
        wait(1)
        assertEquals(setOf(Overlay.QUAKES), feed.state.value.marks.keys)
        assertEquals("the rest is not asked again", 1, count("2.5_day"))
    }

    @Test fun stationsFollowTheMap() = runTest {
        val feed = feed(Overlay.STATIONS)
        wait(1)
        assertTrue(feed.state.value.marks.getValue(Overlay.STATIONS).isNotEmpty())
        feed.look(view.copy(center = LatLon(40.5, -80.05)))
        wait(2)
        assertEquals("a little further is still within what is there", 1, count("metar"))
        feed.look(view.copy(center = LatLon(33.0, -97.0)))
        wait(2)
        assertEquals(2, count("metar"))
        feed.look(view.copy(zoom = 3.0))
        wait(2)
        assertTrue("too many from afar", feed.state.value.marks[Overlay.STATIONS].orEmpty().isEmpty())
    }

    @Test fun windIsAField() = runTest {
        val feed = feed(Overlay.WIND)
        wait(1)
        assertNotNull(feed.state.value.wind)
        feed.configure(emptySet(), units, ZoneId.of("UTC"), null)
        wait(1)
        assertNull(feed.state.value.wind)
    }

    @Test fun lookingBackShowsWhatWasThere() = runTest {
        val feed = feed(Overlay.WARNINGS, Overlay.REPORTS, Overlay.QUAKES)
        wait(1)
        feed.show(Instant.parse("2013-05-20T20:00:00Z"))
        wait(1)
        assertEquals(1, count("sbw.geojson?ts=2013-05-20T20:00:00Z"))
        assertEquals(1, count("lsr.geojson?sts=2013-05-20T19:00:00Z&ets=2013-05-20T23:00:00Z"))
        assertTrue(feed.state.value.marks[Overlay.QUAKES].orEmpty().isEmpty())
        wait(400)
        assertEquals("the past does not change", 1, count("sbw.geojson?ts=2013"))
        feed.show(null)
        wait(1)
        assertTrue(feed.state.value.marks[Overlay.QUAKES].orEmpty().isNotEmpty())
    }

    @Test fun aFailureKeepsWhatWasThereAndIsTriedAgain() = runTest {
        val feed = feed(Overlay.QUAKES)
        wait(1)
        offline = true
        wait(320)
        assertTrue(feed.state.value.marks.getValue(Overlay.QUAKES).isNotEmpty())
        assertEquals(setOf(Overlay.QUAKES), feed.state.value.failed)
        offline = false
        wait(65)
        assertTrue(feed.state.value.failed.isEmpty())
    }

    /** Warnings are nothing to wait a minute for. */
    @Test fun afterAFailureItAsksAgainSoon() = runTest {
        offline = true
        val feed = feed(Overlay.WARNINGS)
        wait(5)
        assertEquals(setOf(Overlay.WARNINGS), feed.state.value.failed)
        offline = false
        wait(15)
        assertTrue(feed.state.value.failed.isEmpty())
        assertTrue(feed.state.value.marks.getValue(Overlay.WARNINGS).isNotEmpty())
    }

    @Test fun whatStaysDownIsLeftAlone() = runTest {
        offline = true
        feed(Overlay.QUAKES)
        wait(300)
        val soon = count("2.5_day")
        wait(600)
        assertTrue("about once a minute: ${count("2.5_day") - soon}", count("2.5_day") - soon in 8..10)
    }

    @Test fun outOfSightItRests() = runTest {
        val feed = feed(Overlay.WARNINGS)
        wait(1)
        feed.active(false)
        wait(600)
        assertEquals(1, count("sbw"))
        feed.active(true)
        wait(1)
        assertEquals(2, count("sbw"))
    }
}
