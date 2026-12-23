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

    /** Parts of the addresses of services that are down, and of those that take their time, in ms. */
    private val down = mutableSetOf<String>()
    private val slow = mutableMapOf<String, Long>()
    private val web = object : Web {
        override suspend fun bytes(url: String, maxAge: Int): ByteArray {
            asked += url
            delay(slow.entries.firstOrNull { it.key in url }?.value ?: 100)
            if (offline || down.any { it in url }) throw IOException()
            // A warning of the past says for which moment it was asked.
            "sbw.geojson?ts=".let { if (it in url) return warning(url.substringAfter(it)).encodeToByteArray() }
            val file = when { "CurrentStorms" in url -> "storms.json"; "sbw" in url -> "warnings.json"; "spcwatch" in url -> "watches.json"; "nexrad_attr" in url -> "cells.json"; "metar" in url -> "metar.json"; "erddap" in url -> "wind.json"; "2.5_day" in url -> "quakes.json"; "lsr" in url -> "reports.json"; else -> throw IOException() }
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
        wait(3)
        assertEquals("every quarter of an hour of the two hours", 9, count("sbw.geojson?ts=2013"))
        assertEquals(1, count("lsr.geojson?sts=2013-05-20T19:00:00Z&ets=2013-05-20T23:00:00Z"))
        assertTrue(feed.state.value.marks[Overlay.QUAKES].orEmpty().isEmpty())
        wait(400)
        assertEquals("the past does not change", 9, count("sbw.geojson?ts=2013"))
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

    private fun titles(feed: OverlayFeed, overlay: Overlay) = feed.state.value.marks[overlay].orEmpty().map { it.title }

    /** The watches come from another door of the service. */
    @Test fun warningsDoWithoutTheWatches() = runTest {
        down += "spcwatch"
        val feed = feed(Overlay.WARNINGS)
        wait(5)
        assertTrue("${titles(feed, Overlay.WARNINGS)}", "Tornado Warning" in titles(feed, Overlay.WARNINGS))
        assertTrue("the warnings are there", feed.state.value.failed.isEmpty())
        down.clear()
        wait(15)
        assertTrue("and the watches soon after they can be had", "Tornado Watch 731" in titles(feed, Overlay.WARNINGS))
    }

    @Test fun warningsDoNotWaitForTheWatches() = runTest {
        slow["spcwatch"] = 20_000
        val feed = feed(Overlay.WARNINGS)
        wait(4)
        assertTrue("Tornado Warning" in titles(feed, Overlay.WARNINGS))
    }

    /** A watch lasts for hours. It is not over because nobody answers for a minute. */
    @Test fun watchesHoldWhileTheirServiceIsSilent() = runTest {
        val feed = feed(Overlay.WARNINGS)
        wait(1)
        assertTrue("Tornado Watch 731" in titles(feed, Overlay.WARNINGS))
        down += "spcwatch"
        wait(130)
        assertTrue("${count("spcwatch")} times", count("spcwatch") >= 3)
        assertTrue("Tornado Watch 731" in titles(feed, Overlay.WARNINGS))
        assertTrue("Tornado Warning" in titles(feed, Overlay.WARNINGS))
        wait(3700)
        assertTrue("but not on the word of an hour ago", "Tornado Watch 731" !in titles(feed, Overlay.WARNINGS))
    }

    /** Where a hurricane is matters more than where it may go. */
    @Test fun aHurricaneIsThereWithoutItsTrack() = runTest {
        down += "NHC_tropical"
        val feed = feed(Overlay.TROPICAL)
        wait(5)
        assertTrue(titles(feed, Overlay.TROPICAL).isNotEmpty())
        assertTrue(feed.state.value.failed.isEmpty())
        val soon = count("CurrentStorms")
        wait(20)
        assertTrue("the rest is asked for again soon", count("CurrentStorms") > soon)
    }

    @Test fun whatFailedInThePastIsTriedAgainToo() = runTest {
        val feed = feed(Overlay.WARNINGS)
        wait(1)
        offline = true
        feed.show(Instant.parse("2013-05-20T20:00:00Z"))
        wait(1)
        assertTrue("today's warnings have no place there", titles(feed, Overlay.WARNINGS).isEmpty())
        assertEquals(setOf(Overlay.WARNINGS), feed.state.value.failed)
        offline = false
        wait(15)
        assertTrue(feed.state.value.failed.isEmpty())
        assertTrue(titles(feed, Overlay.WARNINGS).isNotEmpty())
    }

    /** The loop goes through a quarter of an hour in half a second. That is no time to ask anybody. */
    @Test fun theWarningsOfThePastWaitForTheirTime() = runTest {
        slow["2013"] = 700
        slow["spcwatch"] = 700
        val feed = feed(Overlay.WARNINGS)
        val from = Instant.parse("2013-05-20T20:07:00Z")
        for (step in 0L..24L) { feed.show(from, from.plusSeconds(step * 300)); advanceTimeBy(170); runCurrent() }
        wait(10)
        val before = asked.size
        for ((minutes, quarter) in listOf(0L to "20:00", 7L to "20:00", 8L to "20:15", 52L to "20:45", 120L to "22:00", 3L to "20:00")) {
            feed.show(from, from.plusSeconds(minutes * 60))
            assertEquals("after $minutes minutes", listOf("At 2013-05-20T$quarter:00Z"), titles(feed, Overlay.WARNINGS).filter { it.startsWith("At") })
        }
        assertEquals("nobody is asked for it again", before, asked.size)
        assertEquals("one after another, and none was given up", 9, count("sbw.geojson?ts=2013"))
    }

    @Test fun whatIsTurnedOffStaysOffInThePast() = runTest {
        val feed = feed(Overlay.WARNINGS, Overlay.REPORTS)
        val from = Instant.parse("2013-05-20T20:00:00Z")
        feed.show(from)
        wait(5)
        assertTrue(titles(feed, Overlay.WARNINGS).isNotEmpty())
        feed.configure(setOf(Overlay.REPORTS), units, ZoneId.of("UTC"), null)
        feed.show(from, from.plusSeconds(1800))
        wait(1)
        assertEquals(setOf(Overlay.REPORTS), feed.state.value.marks.keys)
    }

    private fun warning(at: String) = """{"features": [{"type": "Feature", "geometry": {"type": "Polygon", "coordinates": [[[-97.6, 35.2], [-97.3, 35.2], [-97.3, 35.5], [-97.6, 35.2]]]}, "properties": {"phenomena": "TO", "ps": "At $at"}}]}"""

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
