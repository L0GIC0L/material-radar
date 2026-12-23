package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.Fixtures
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.delay

/** Answers from the recorded files, and fails where told to. */
class FakeWeb : Web {
    val asked = ConcurrentLinkedQueue<String>()
    val down = mutableMapOf<String, IOException>()
    var forecast = Fixtures.text("weather/forecast.json")

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        asked += url
        delay(100)
        down.entries.firstOrNull { it.key in url }?.let { throw it.value }
        return when {
            "air-quality" in url -> Fixtures.text("weather/air.json")
            "geocoding" in url -> Fixtures.text("weather/places.json")
            "alerts/active" in url -> Fixtures.text("weather/alerts.json")
            "/points/" in url -> """{"properties":{"relativeLocation":{"properties":{"city":"Pittsburgh","state":"PA"}}}}"""
            "v1/forecast" in url -> forecast
            else -> throw WebError(404)
        }.encodeToByteArray()
    }

    fun count(part: String) = asked.count { part in it }
}
