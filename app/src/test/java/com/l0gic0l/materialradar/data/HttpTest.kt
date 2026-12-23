package com.l0gic0l.materialradar.data

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HttpTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer().apply { start() }
    private val http by lazy { Http(folder.root) }
    private val url get() = server.url("/x").toString()

    @After fun stop() = server.shutdown()

    @Test fun keepsAnAnswerAsLongAsAskedTo() = runBlocking {
        server.enqueue(MockResponse().setBody("one").setHeader("Cache-Control", "no-store, must-revalidate").setHeader("Pragma", "no-cache").setHeader("Vary", "*"))
        server.enqueue(MockResponse().setBody("two"))
        assertEquals("one", http.text(url, maxAge = 600))
        assertEquals("one", http.text(url, maxAge = 600))
        assertEquals(1, server.requestCount)
        // Someone who wants it fresh gets it fresh.
        assertEquals("two", http.text(url))
        assertEquals(2, server.requestCount)
    }

    @Test fun saysWhoAsksWithoutSayingWhoItIs() = runBlocking {
        server.enqueue(MockResponse().setBody("ok"))
        http.text(url)
        val agent = server.takeRequest().getHeader("User-Agent")!!
        assertTrue(agent, agent.startsWith("AndroidWeatherApp/"))
    }

    @Test fun failuresAreTold() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        try { http.text(url); fail() } catch (e: WebError) { assertEquals(429, e.code) }
    }

    @Test fun givingUpStopsTheTransfer() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = async { http.text(url) }
        delay(300)
        val start = System.nanoTime()
        job.cancelAndJoin()
        assertTrue((System.nanoTime() - start) < 2_000_000_000L)
    }
}
