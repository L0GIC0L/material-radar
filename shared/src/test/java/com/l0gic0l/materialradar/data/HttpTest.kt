package com.l0gic0l.materialradar.data

import java.io.FilterOutputStream
import java.io.OutputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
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

    /** On the road a connection is dropped now and then; the next one mostly holds. */
    @Test fun asksOnceMoreWhenTheConnectionIsDropped() = runBlocking {
        fun drop() = server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        drop()
        // Closed after it, because OkHttp has a second try of its own for a connection it uses again.
        server.enqueue(MockResponse().setBody("well").setHeader("Connection", "close"))
        assertEquals("well", http.text(url))
        repeat(3) { drop() }
        try { http.text(url); fail() } catch (e: java.io.IOException) { assertEquals("not again and again", 4, server.requestCount) }
    }

    /** Now and then a server takes the call and then says nothing, or a phone has just moved from mobile data to Wi-Fi. */
    @Test fun asksOnceMoreWhenAConnectionStaysSilent() = runBlocking {
        val http = Http(folder.newFolder(), patience = 400)
        fun silence() = server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        silence()
        server.enqueue(MockResponse().setBody("fair").setHeader("Connection", "close"))
        val start = System.nanoTime()
        assertEquals("fair", http.text(url))
        assertTrue("it took ${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 3_000_000_000L)
        assertEquals(2, server.requestCount)
        repeat(3) { silence() }
        try { http.text(url); fail() } catch (e: SocketTimeoutException) { assertEquals("not again and again", 4, server.requestCount) }
    }

    /** When a phone moves from mobile data to Wi-Fi, the old connection is still there by its own account. */
    @Test fun aConnectionThatHasDiedIsNotUsedAgain() = runBlocking {
        server.protocols = listOf(Protocol.H2_PRIOR_KNOWLEDGE)
        repeat(3) { server.enqueue(MockResponse().setBody("fair")) }
        val made = CopyOnWriteArrayList<Fading>()
        val http = Http(folder.newFolder(), patience = 400, base = OkHttpClient.Builder().protocols(server.protocols).socketFactory(Network { Fading().also(made::add) }).build())
        assertEquals("fair", http.text(url))
        // On some machines "localhost" has two addresses, and each of them gets a socket.
        made.forEach { it.died = true }
        assertEquals("fair", http.text(url))
    }

    /** What takes a service long to draw may take longer, and is not asked for twice. */
    @Test fun aPictureMayTakeItsTime() = runBlocking {
        server.enqueue(MockResponse().setBody("rain").setHeadersDelay(900, TimeUnit.MILLISECONDS))
        assertEquals("rain", Http(folder.newFolder(), patience = 300).bytes(url).decodeToString())
        assertEquals(1, server.requestCount)
    }

    @Test fun givingUpStopsTheTransfer() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = async { http.text(url) }
        delay(300)
        val start = System.nanoTime()
        job.cancelAndJoin()
        assertTrue((System.nanoTime() - start) < 2_000_000_000L)
    }

    /** Loses whatever is sent by IPv6, so that one waits for an answer as long as one can. */
    private class Half : Socket() {
        override fun connect(to: SocketAddress, timeout: Int) {
            if ((to as InetSocketAddress).address !is Inet6Address) return super.connect(to, timeout)
            val end = System.nanoTime() + timeout * 1_000_000L
            while (System.nanoTime() < end) { if (isClosed) throw SocketException("given up"); Thread.sleep(10) }
            throw SocketTimeoutException("no answer")
        }
    }

    /** Once it has [died] it still takes whatever it is given, and passes nothing on. */
    private class Fading : Socket() {
        @Volatile var died = false
        override fun getOutputStream(): OutputStream = object : FilterOutputStream(super.getOutputStream()) {
            override fun write(bytes: ByteArray, from: Int, count: Int) { if (!died) out.write(bytes, from, count) }
        }
    }

    private class Network(private val connection: () -> Socket) : SocketFactory() {
        override fun createSocket() = connection()
        override fun createSocket(host: String, port: Int) = throw UnsupportedOperationException()
        override fun createSocket(host: String, port: Int, from: InetAddress, by: Int) = throw UnsupportedOperationException()
        override fun createSocket(host: InetAddress, port: Int) = throw UnsupportedOperationException()
        override fun createSocket(host: InetAddress, port: Int, from: InetAddress, by: Int) = throw UnsupportedOperationException()
    }

    /** NOAA's servers have two addresses of the newer kind, and phones ask those first. */
    @Test fun anAddressThatDoesNotAnswerHoldsNothingUp() = runBlocking {
        server.enqueue(MockResponse().setBody("rain"))
        val book = object : Dns { override fun lookup(hostname: String) = listOf("2001:db8::1", "2001:db8::2", "127.0.0.1").map(InetAddress::getByName) }
        val http = Http(folder.newFolder(), base = OkHttpClient.Builder().dns(book).socketFactory(Network(::Half)).build())
        val start = System.nanoTime()
        val answer = http.bytes("http://radar.test:${server.port}/").decodeToString()
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals("rain", answer)
        assertTrue("it took $ms ms", ms < 3000)
    }

    @Test fun takesNoMoreRoomThanItIsGiven() {
        assertEquals(48L shl 20, Http(folder.newFolder(), room = 48L shl 20).client.cache!!.maxSize())
        assertEquals("on a phone", 160L shl 20, http.client.cache!!.maxSize())
    }
}
