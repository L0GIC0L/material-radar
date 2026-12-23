package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.delay

/** Every service at once: pictures of a single color in the size asked for, at times that move on with the clock. */
class FakeRadar(private val now: () -> Long) : Web {
    val pictures = mutableListOf<String>()
    val down = mutableSetOf<String>()

    /** Seconds by which NOAA is behind. */
    var late = 0L

    /** Seconds by which the stations are behind. */
    var silent = 0L

    /** 30 dBZ of rain on NOAA's scale. */
    var noaa = 0xFF0B880F.toInt()

    /** 36 dBZ, which is what each single station sees. */
    private val station by lazy { Keys.noaa.colorOf(Scales.dbz(36.0).toInt() and 0xFF) or (0xFF shl 24) }

    private fun times(step: Long, count: Int, late: Long = 0, after: Long = 0) = ((now() - late - after) / step * step + after).let { last -> (count - 1 downTo 0).joinToString(",") { Instant.ofEpochSecond(last - it * step).toString().replace("Z", ".000Z") } }
    private fun layers(vararg names: String, times: String) = names.joinToString("") { "<Layer><Name>$it</Name><Extent name=\"time\" default=\"x\">$times</Extent></Layer>" }

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        delay(200)
        down.firstOrNull { it in url }?.let { throw if (it == "offline") IOException() else WebError(503) }
        if ("offline" in down) throw IOException()
        fun size(name: String) = Regex("[?&]$name=(\\d+)").find(url)!!.groupValues[1].toInt()
        val text = when {
            "GetCapabilities" in url && "/geoserver/conus/" in url -> layers("conus_bref_qcd", "conus_cref_qcd", "conus_neet_v18", times = times(120, 60, late))
            // A scan every five minutes, a while after the round ones.
            "GetCapabilities" in url && "opengeo" in url -> Regex("/geoserver/(\\w+)/").find(url)!!.groupValues[1].let { layers("${it}_sr_bvel", "${it}_sr_bref", times = times(300, 24, silent, after = 80)) }
            "GetCapabilities" in url && "satellite" in url -> layers("goes_longwave_imagery", times = times(300, 78))
            "GetCapabilities" in url && "lightning" in url -> layers("ldn_lightning_strike_density", times = times(900, 16, late = 900))
            "weather-maps.json" in url -> """{"host":"https://tilecache.rainviewer.com","radar":{"past":[${(12 downTo 0).joinToString(",") { ((now() / 600 - it) * 600).let { t -> "{\"time\":$t,\"path\":\"/v2/radar/$t\"}" } }}]}}"""
            "refd_0000.json" in url -> """{"model_init_utc": "${Instant.ofEpochSecond(now() / 3600 * 3600 - 3600)}"}"""
            else -> null
        }
        if (text != null) return text.encodeToByteArray()
        synchronized(pictures) { pictures += url }
        return when {
            "pcpn_typ" in url -> png(size("width"), size("height"), 0xFF0450A4.toInt())
            "_sr_bref" in url -> png(size("width"), size("height"), station)
            "rainviewer" in url -> png(512, 512, 0xFF0088BB.toInt())
            "tile.py" in url -> png(256, 256, 0xFF04E9E7.toInt())
            "satellite" in url -> png(size("width"), size("height"), 0xFFB4B4B4.toInt())
            "lightning" in url -> png(size("width"), size("height"), 0xFFFF0000.toInt())
            else -> png(size("width"), size("height"), noaa)
        }
    }

    fun count(part: String) = synchronized(pictures) { pictures.count { part in it } }

    companion object {
        private val made = mutableMapOf<Triple<Int, Int, Int>, ByteArray>()
        fun png(width: Int, height: Int, color: Int): ByteArray = synchronized(made) {
            made.getOrPut(Triple(width, height, color)) {
                val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }
        }
    }
}
