package com.l0gic0l.materialradar.data

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** What the app asks the network for. Tests answer in its place. */
interface Web {
    /** What is behind [url]; a copy up to [maxAge] seconds old will do. */
    suspend fun bytes(url: String, maxAge: Int = 0): ByteArray

    suspend fun text(url: String, maxAge: Int = 0): String = bytes(url, maxAge).decodeToString()
}

/** The service answered, but not with what was asked for. */
class WebError(val code: Int) : IOException("HTTP $code")

/**
 * The one connection to the network, with a cache of up to [room] bytes on disk so that radar pictures are fetched once.
 * A connection over which no word comes for [patience] ms is given up for another.
 */
class Http(cacheDir: File, room: Long = 160L shl 20, patience: Long = 6_000, base: OkHttpClient = OkHttpClient()) : Web {
    /** Seconds to keep the answer for, whatever the service says about it. */
    private class Keep(val seconds: Int)

    val client: OkHttpClient = base.newBuilder()
        .cache(Cache(File(cacheDir, "http"), room))
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS)
        .dispatcher(Dispatcher().apply { maxRequests = 24; maxRequestsPerHost = 8 })
        .addInterceptor { chain ->
            val request = chain.request().newBuilder().header("User-Agent", AGENT).build()
            try {
                chain.proceed(request)
            } catch (e: IOException) {
                // A connection that was dropped is worth another try. No connection, or a wait that was too long, is not.
                if (chain.call().isCanceled() || e is InterruptedIOException || e is UnknownHostException) throw e
                chain.proceed(request)
            }
        }
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val keep = chain.request().tag(Keep::class.java)
            if (keep == null || !response.isSuccessful) response
            else response.newBuilder().removeHeader("Pragma").removeHeader("Expires").removeHeader("Vary").removeHeader("Age").header("Cache-Control", "public, max-age=${keep.seconds}").build()
        }
        .build()

    private val quick = client.newBuilder().connectTimeout(patience, TimeUnit.MILLISECONDS).readTimeout(patience, TimeUnit.MILLISECONDS).build()
    private val calm = client.newBuilder().readTimeout(3 * patience, TimeUnit.MILLISECONDS).build()

    override suspend fun bytes(url: String, maxAge: Int): ByteArray = fetch(client, url, maxAge)

    /**
     * Words are few and mostly there within a second. Now and then nothing comes at all over a connection that was made,
     * because the server does not get round to it or the phone has just moved from mobile data to Wi-Fi.
     */
    override suspend fun text(url: String, maxAge: Int): String = try {
        fetch(quick, url, maxAge)
    } catch (e: SocketTimeoutException) {
        // OkHttp takes a second to find out that a connection is dead, and would use it again until then.
        delay(1_100)
        fetch(calm, url, maxAge)
    }.decodeToString()

    private suspend fun fetch(client: OkHttpClient, url: String, maxAge: Int): ByteArray {
        val request = Request.Builder().url(url).apply {
            if (maxAge > 0) tag(Keep::class.java, Keep(maxAge)) else cacheControl(CacheControl.FORCE_NETWORK)
        }.build()
        return client.newCall(request).await().use { r -> if (r.isSuccessful) r.body.bytes() else throw WebError(r.code) }
    }

    /** Reads the whole body before it returns, off the caller's thread. */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (c.isActive) c.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                val whole = try {
                    val body = response.body
                    response.newBuilder().body(body.bytes().toResponseBody(body.contentType())).build()
                } catch (e: IOException) {
                    return onFailure(call, e)
                }
                c.resume(whole) { _, r, _ -> r.close() }
            }
        })
    }

    private companion object {
        /** Says what kind of program asks, which api.weather.gov wants to know, and nothing about who. */
        const val AGENT = "AndroidWeatherApp/1.0"
    }
}
