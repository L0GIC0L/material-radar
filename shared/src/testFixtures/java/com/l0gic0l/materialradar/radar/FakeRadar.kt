package com.l0gic0l.materialradar.radar

import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.Mercator
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.data.WebError
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay

/** Every service at once: pictures of a single color in the size asked for, at times that move on with the clock. */
class FakeRadar(private val now: () -> Long) : Web {
    val pictures = mutableListOf<String>()
    val down = mutableSetOf<String>()

    /** Milliseconds a service takes for what has this in its address. */
    val slow = mutableMapOf<String, Long>()

    /** Seconds by which NOAA is behind. */
    var late = 0L

    /** Seconds by which the stations are behind. */
    var silent = 0L

    /** 30 dBZ of rain on NOAA's scale. */
    var noaa = 0xFF0B880F.toInt()

    /**
     * When a lone storm is over Pittsburgh, instead of the same rain all over the world. It goes east by [PACE] pixels
     * of level 7 in five minutes, and so do the clouds and the forecast.
     */
    var storm: Long? = null

    /** By how many of those pixels the forecast has the storm too far south. */
    var astray = 0.0

    /** 36 dBZ, which is what each single station sees. */
    private val station by lazy { Keys.noaa.colorOf(Scales.dbz(36.0).toInt() and 0xFF) or (0xFF shl 24) }

    private fun times(step: Long, count: Int, late: Long = 0, after: Long = 0) = ((now() - late - after) / step * step + after).let { last -> (count - 1 downTo 0).joinToString(",") { Instant.ofEpochSecond(last - it * step).toString().replace("Z", ".000Z") } }

    /** When the newest run of the model started: there is one every hour, and it takes an hour. */
    private val run get() = now() / 3600 * 3600 - 3600
    private fun layers(vararg names: String, times: String) = names.joinToString("") { "<Layer><Name>$it</Name><Extent name=\"time\" default=\"x\">$times</Extent></Layer>" }

    override suspend fun bytes(url: String, maxAge: Int): ByteArray {
        delay(slow.entries.firstOrNull { it.key in url }?.value ?: 200)
        if ("offline" in down) throw IOException()
        if (down.any { it in url }) throw WebError(503)
        fun size(name: String) = Regex("[?&]$name=(\\d+)").find(url)!!.groupValues[1].toInt()
        val text = when {
            "GetCapabilities" in url && "/geoserver/conus/" in url -> layers("conus_bref_qcd", "conus_cref_qcd", "conus_neet_v18", times = times(120, 60, late))
            // A scan every five minutes, a while after the round ones.
            "GetCapabilities" in url && "opengeo" in url -> Regex("/geoserver/(\\w+)/").find(url)!!.groupValues[1].let { layers("${it}_sr_bvel", "${it}_sr_bref", times = times(300, 24, silent, after = 80)) }
            "GetCapabilities" in url && "satellite" in url -> layers("goes_longwave_imagery", times = times(300, 78))
            "GetCapabilities" in url && "lightning" in url -> layers("ldn_lightning_strike_density", times = times(900, 16, late = 900))
            "weather-maps.json" in url -> """{"host":"https://tilecache.rainviewer.com","radar":{"past":[${(12 downTo 0).joinToString(",") { ((now() / 600 - it) * 600).let { t -> "{\"time\":$t,\"path\":\"/v2/radar/$t\"}" } }}]}}"""
            "refd_0000.json" in url -> """{"model_init_utc": "${Instant.ofEpochSecond(run)}"}"""
            else -> null
        }
        if (text != null) return text.encodeToByteArray()
        synchronized(pictures) { pictures += url }
        storm?.let { over -> stormy(url, over)?.let { return it } }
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

    /** The storm as the picture at [url] has it, if that is one that shows storms. */
    private fun stormy(url: String, over: Long): ByteArray? {
        val tile = Regex("-F(\\d+)-(\\d+)/(\\d+)/(\\d+)/(\\d+)").find(url)?.groupValues?.drop(1)
        val size: Int
        val high: Int
        val west: Double
        val north: Double
        val wide: Double
        val time: Long
        if (tile != null) {
            size = 256
            high = 256
            wide = 1.0 / (1 shl tile[2].toInt())
            west = tile[3].toInt() * wide
            north = tile[4].toInt() * wide
            // 0 is the newest run, whichever that is when someone asks.
            val from = if (tile[1] == "0") run else LocalDateTime.parse(tile[1], DateTimeFormatter.ofPattern("yyyyMMddHHmm")).toEpochSecond(ZoneOffset.UTC)
            time = from + tile[0].toInt() * 60
        } else {
            if ("_qcd" !in url && "satellite" !in url) return null
            fun number(name: String) = Regex("[?&]$name=(\\d+)").find(url)!!.groupValues[1].toInt()
            val box = url.substringAfter("bbox=").substringBefore('&').split(',').map { (it.toDouble() / Mercator.HALF + 1) / 2 }
            size = number("width")
            high = number("height")
            west = box[0]
            north = 1 - box[3]
            wide = box[2] - box[0]
            time = Instant.parse(url.substringAfter("time=").substringBefore('&')).epochSecond
        }
        val color = when { tile != null -> Keys.hrrrType.colorOf(Scales.typed(Kind.RAIN, 45.0).toInt() and 0xFF); "satellite" in url -> 0xE0E0E0; else -> Keys.noaa.colorOf(Scales.dbz(45.0).toInt() and 0xFF) }
        val b = Bitmap.createBitmap(size, high, Bitmap.Config.ARGB_8888).apply { eraseColor(if ("satellite" in url) 0xFF101010.toInt() else 0) }
        val px = size / wide
        val x = (Mercator.x(-80.0) + (time - over) / 300.0 * PACE / (256 shl 7) - west) * px
        val y = (Mercator.y(40.44) + (if (tile != null) astray else 0.0) / (256 shl 7) - north) * px
        android.graphics.Canvas(b).drawCircle(x.toFloat(), y.toFloat(), (WIDE / (256 shl 7) * px).toFloat(), android.graphics.Paint().apply { isAntiAlias = false; this.color = color or (0xFF shl 24) })
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    fun count(part: String) = synchronized(pictures) { pictures.count { part in it } }

    companion object {
        /** How far the storm goes in five minutes, and how far it reaches, in pixels of level 7. */
        const val PACE = 8.0
        const val WIDE = 24.0
        private val made = mutableMapOf<Triple<Int, Int, Int>, ByteArray>()
        fun png(width: Int, height: Int, color: Int): ByteArray = synchronized(made) {
            made.getOrPut(Triple(width, height, color)) {
                val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }
        }
    }
}

/** A display that takes a frame [hertz] times a second, the first one after [first] milliseconds, where the [time] is that of a test. */
class FakeDisplay(private val time: () -> Long, hertz: Double = 60.0, private val first: Double = 0.0) : Frames {
    private val every = 1000 / hertz
    override val now get() = time().toDouble()

    override suspend fun next(): Double {
        // The one that is just now is not the next one, even if it is a trillionth of a millisecond away.
        val at = first + (floor((now - first) / every + 1e-6) + 1) * every
        delay(ceil(at - now).toLong())
        return at
    }
}
