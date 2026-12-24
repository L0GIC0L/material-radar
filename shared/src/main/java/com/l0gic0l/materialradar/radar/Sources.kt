package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.StateJson
import com.l0gic0l.materialradar.data.Web
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** A picture a source has: when it is valid, and how the source calls it. */
data class Moment(val time: Long, val key: String)

/** Someone who has pictures of the world at different times. */
interface RadarSource {
    val name: String

    /** Whom to thank, as they ask for it. */
    val credit: String
    val scale: Scale

    /** The levels of the pyramid it has pictures for. */
    val levels: IntRange

    /** Windows start and end at multiples of this many pixels. */
    val grid: Int get() = 64

    /** What it shows, however finely: until its own picture is there, one of the same subject does. */
    val subject: RadarSource get() = this

    /** What there is, from the oldest to the newest. */
    suspend fun moments(web: Web): List<Moment>

    /** Null when what came back was not a picture. */
    suspend fun load(web: Web, moment: Moment, window: MapWindow): Frame?

    companion object {
        /** The measured radars for what the map shows, the best one first; [now] is the station that is being used. The last one is there for the whole world. */
        fun measured(center: LatLon, zoom: Double, product: Product, sharp: Boolean, now: Site? = null): List<RadarSource> {
            val region = (if (zoom < 2.6) null else Mosaic.Region.entries.firstOrNull { center in it }) ?: return listOf(RainViewer())
            val mosaic = Mosaic(region, product)
            val stations = if (sharp && zoom >= Closeup.FROM && (product == Product.TYPE || product == Product.REFLECTIVITY)) Sites.close(center, now) else emptyList()
            return stations.map { Closeup(mosaic, it) } + mosaic + RainViewer()
        }

        fun ahead(center: LatLon, zoom: Double, product: Product): RadarSource? =
            if (zoom < 2.6 || center !in Mosaic.Region.CONUS || product == Product.TOPS) null else Hrrr(typed = product == Product.TYPE)

        /** Seconds to keep a picture: it never changes, and is not asked for again once it has left the loop. */
        internal const val KEEP = 6 * 3600
        internal const val NEWS = 40
    }
}

/** One picture from a map server that speaks WMS. */
private suspend fun map(web: Web, base: String, layer: String, window: MapWindow, time: String?, format: String = "image/png8", shrink: Int = 1): Pixels? {
    val w = window.width / shrink
    val h = window.height / shrink
    val url = "$base?service=WMS&version=1.1.1&request=GetMap&layers=$layer&styles=&format=$format&transparent=true&srs=EPSG:3857&width=$w&height=$h&bbox=${window.bbox()}" + if (time == null) "" else "&time=$time"
    return Pixels.decode(web.bytes(url, RadarSource.KEEP))?.takeIf { it.width == w && it.height == h }
}

/** The times a layer has, from the server's own description of it. */
internal fun timesOf(capabilities: String, layer: String): List<Moment> {
    val from = capabilities.indexOf("<Name>$layer</Name>").takeIf { it >= 0 } ?: return emptyList()
    val list = Regex("<(?:Extent|Dimension)[^>]*name=\"time\"[^>]*[^>/]>([^<]+)<").find(capabilities, from)?.groupValues?.get(1) ?: return emptyList()
    return list.trim().split(',').mapNotNull { t -> runCatching { Moment(Instant.parse(t.trim()).epochSecond, t.trim()) }.getOrNull() }.sortedBy { it.time }
}

/** Puts together a window from square tiles; all of them, or nothing. */
private suspend fun tiles(web: Web, window: MapWindow, size: Int, key: ColorKey, url: (Tile) -> String): ByteArray? = coroutineScope {
    val out = ByteArray(window.width * window.height)
    val complete = window.tiles(size).map { t ->
        async {
            val p = Pixels.decode(web.bytes(url(t), RadarSource.KEEP)) ?: return@async false
            if (p.width != size) return@async false
            for (y in maxOf(0, -t.top) until minOf(size, window.height - t.top)) for (x in maxOf(0, -t.left) until minOf(size, window.width - t.left)) out[(y + t.top) * window.width + x + t.left] = key.read(p.argb[y * size + x])
            true
        }
    }.awaitAll()
    out.takeIf { complete.all { it } }
}

/** NOAA's mosaic of all US radars, every two minutes at about a kilometer. */
class Mosaic(private val region: Region, private val product: Product) : RadarSource {
    enum class Region(val id: String, private val south: Double, private val north: Double, private val west: Double, private val east: Double) {
        CARIBBEAN("carib", 11.0, 23.0, -90.0, -60.0), CONUS("conus", 21.0, 53.5, -129.0, -62.0), ALASKA("alaska", 51.0, 72.0, -176.0, -126.0), HAWAII("hawaii", 15.0, 26.0, -164.0, -151.0), GUAM("guam", 9.0, 18.0, 140.0, 150.0);

        operator fun contains(at: LatLon) = at.lat in south..north && at.lon in west..east
    }

    override val name get() = "NOAA"
    override val credit get() = "NOAA"
    override val scale get() = when (product) { Product.TYPE -> Scale.TYPED; Product.TOPS -> Scale.KFT; else -> Scale.DBZ }
    override val levels get() = 3..8
    private val layer = "${region.id}_" + when (product) { Product.TYPE, Product.REFLECTIVITY -> "bref_qcd"; Product.COMPOSITE -> "cref_qcd"; Product.TOPS -> "neet_v18" }
    private fun base(layer: String) = "https://opengeo.ncep.noaa.gov/geoserver/${region.id}/$layer/ows"

    override suspend fun moments(web: Web) = timesOf(web.text("${base(layer)}?service=WMS&version=1.1.1&request=GetCapabilities", RadarSource.NEWS), layer)

    override suspend fun load(web: Web, moment: Moment, window: MapWindow): Frame? = load(web, moment.key, window, 1) { it }

    /** The picture called [key] with a pixel for each [times] of the [window] each way, and what [refine] makes of it for all of them. */
    internal suspend fun load(web: Web, key: String, window: MapWindow, times: Int, refine: suspend (ByteArray) -> ByteArray): Frame? = coroutineScope {
        val type = async {
            if (product != Product.TYPE) return@async null
            // Without knowing where it snows there is still a radar.
            try { map(web, base("${region.id}_pcpn_typ"), "${region.id}_pcpn_typ", window, key, shrink = 2 * times) } catch (e: IOException) { null }
        }
        val p = map(web, base(layer), layer, window, key, shrink = times) ?: return@coroutineScope null.also { type.cancel() }
        val data = refine((if (product == Product.TOPS) Keys.tops else Keys.noaa).read(p.argb))
        if (product != Product.TYPE) return@coroutineScope Frame(data, window, scale)
        val t = type.await()
        val types = if (t == null) ByteArray(1) else Keys.noaaType.read(t.argb)
        Frame(TypeMap.merge(data, window.width, window.height, types, t?.width ?: 1, t?.height ?: 1), window, scale)
    }

    override fun equals(other: Any?) = other is Mosaic && other.region == region && other.product == product
    override fun hashCode() = region.hashCode() * 31 + product.hashCode()
}

/** A single radar station, every four to ten minutes at a quarter of a kilometer. */
class Station(val id: String, val velocity: Boolean) : RadarSource {
    private val site = id.lowercase(Locale.US)
    private val layer = "${site}_sr_" + if (velocity) "bvel" else "bref"
    private val base = "https://opengeo.ncep.noaa.gov/geoserver/$site/$layer/ows"
    override val name get() = id
    override val credit get() = "NOAA"
    override val scale get() = if (velocity) Scale.KNOTS else Scale.DBZ
    override val levels get() = 5..10

    override suspend fun moments(web: Web) = timesOf(web.text("$base?service=WMS&version=1.1.1&request=GetCapabilities", RadarSource.NEWS), layer)
    override suspend fun load(web: Web, moment: Moment, window: MapWindow) =
        map(web, base, layer, window, moment.key.ifEmpty { null })?.let { Frame((if (velocity) Keys.velocity else Keys.noaa).read(it.argb), window, scale) }

    override fun equals(other: Any?) = other is Station && other.id == id && other.velocity == velocity
    override fun hashCode() = id.hashCode() * 2 + if (velocity) 1 else 0
}

/** Radars of the whole world, every ten minutes at about a kilometer. */
class RainViewer : RadarSource {
    override val name get() = "RainViewer"
    override val credit get() = "RainViewer"
    override val scale get() = Scale.TYPED
    override val levels get() = 2..7

    /** Twice the usual size, since only so many requests a minute are allowed. */
    override val grid get() = 512

    override suspend fun moments(web: Web): List<Moment> {
        val root = StateJson.parseToJsonElement(web.text("https://api.rainviewer.com/public/weather-maps.json", RadarSource.NEWS)).jsonObject
        val host = root.getValue("host").jsonPrimitive.content
        return root.getValue("radar").jsonObject.getValue("past").jsonArray.map { f -> f.jsonObject.let { Moment(it.getValue("time").jsonPrimitive.long, host + it.getValue("path").jsonPrimitive.content) } }.sortedBy { it.time }
    }

    override suspend fun load(web: Web, moment: Moment, window: MapWindow) =
        tiles(web, window, 512, Keys.rainViewer) { "${moment.key}/512/${it.zoom}/${it.x}/${it.y}/2/0_1.png" }?.let { Frame(it, window, scale) }

    override fun equals(other: Any?) = other is RainViewer
    override fun hashCode() = 1
}

/** The radar of the next 18 hours, as NOAA's HRRR model computes it every hour. */
class Hrrr(private val typed: Boolean) : RadarSource {
    override val name get() = "HRRR"
    override val credit get() = "IEM"
    override val scale get() = if (typed) Scale.TYPED else Scale.DBZ

    /** The model's squares are three kilometers wide. */
    override val levels get() = 3..6
    override val grid get() = 256

    override suspend fun moments(web: Web): List<Moment> {
        // A new run comes in within a minute or two, from the first hour to the last. The last one has it when all of it is there.
        val run = Instant.parse(StateJson.parseToJsonElement(web.text("https://mesonet.agron.iastate.edu/data/gis/images/4326/hrrr/refd_1080.json", RadarSource.NEWS * 4)).jsonObject.getValue("model_init_utc").jsonPrimitive.content)
        // Pictures are kept for longer than a run is the newest, so each has to say which one it is from.
        return (0..1080 step 15).map { Moment(run.epochSecond + it * 60, "F%04d-%s".format(Locale.US, it, RUN.format(run.atOffset(ZoneOffset.UTC)))) }
    }

    override suspend fun load(web: Web, moment: Moment, window: MapWindow) =
        tiles(web, window, 256, if (typed) Keys.hrrrType else Keys.iem) { "https://mesonet.agron.iastate.edu/cache/tile.py/1.0.0/hrrr::${if (typed) "REFP" else "REFD"}-${moment.key}/${it.zoom}/${it.x}/${it.y}.png" }?.let { Frame(it, window, scale) }

    override fun equals(other: Any?) = other is Hrrr && other.typed == typed
    override fun hashCode() = if (typed) 3 else 2

    private companion object {
        val RUN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmm", Locale.US)
    }
}

/** Radar of the lower 48 states at any time since 2010, in steps of five minutes. */
class Archive(private val from: Instant, private val minutes: Int) : RadarSource {
    override val name get() = "Archive"
    override val credit get() = "NOAA, IEM"
    override val scale get() = Scale.DBZ
    override val levels get() = 3..8

    override suspend fun moments(web: Web): List<Moment> {
        val start = from.epochSecond / 300 * 300
        return (0..minutes step 5).map { m -> (start + m * 60).let { Moment(it, STAMP.format(Instant.ofEpochSecond(it).atOffset(ZoneOffset.UTC))) } }
    }

    override suspend fun load(web: Web, moment: Moment, window: MapWindow) =
        map(web, "https://mesonet.agron.iastate.edu/cgi-bin/wms/nexrad/n0q-t.cgi", "nexrad-n0q-wmst", window, moment.key, "image/png")?.let { Frame(Keys.iem.read(it.argb), window, scale) }

    override fun equals(other: Any?) = other is Archive && other.from == from && other.minutes == minutes
    override fun hashCode() = from.hashCode() + minutes

    companion object {
        /** The first year with a picture every five minutes. */
        const val FIRST_YEAR = 2011
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
    }
}

/** Clouds from space: every five minutes over the Americas, every hour elsewhere. */
class Satellite(private val kind: SatelliteKind, private val americas: Boolean) : RadarSource {
    private val layer = if (americas) when (kind) { SatelliteKind.VISIBLE -> "goes_visible_imagery"; SatelliteKind.VAPOR -> "goes_water_vapor_imagery"; else -> "goes_longwave_imagery" }
    else when (kind) { SatelliteKind.VISIBLE -> "global_visible_imagery_mosaic"; SatelliteKind.VAPOR -> "global_water_vapor_imagery_mosaic"; else -> "global_longwave_imagery_mosaic" }
    override val name get() = if (americas) "GOES" else "Satellites"
    override val credit get() = "NOAA"
    override val scale get() = if (kind == SatelliteKind.VAPOR) Scale.VAPOR else Scale.CLOUDS
    override val levels get() = 2..6
    override val grid get() = 128

    override suspend fun moments(web: Web) = timesOf(web.text("$BASE?service=WMS&version=1.3.0&request=GetCapabilities", RadarSource.NEWS * 3), layer)
    override suspend fun load(web: Web, moment: Moment, window: MapWindow) = map(web, BASE, layer, window, moment.key)?.let { Frame(Keys.gray.read(it.argb), window, scale) }

    override fun equals(other: Any?) = other is Satellite && other.layer == layer
    override fun hashCode() = layer.hashCode()

    companion object {
        private const val BASE = "https://nowcoast.noaa.gov/geoserver/satellite/wms"
        fun of(kind: SatelliteKind, center: LatLon) = Satellite(kind, americas = center.lon in -170.0..-20.0 && center.lat in -50.0..52.0)
    }
}

/** Where lightning struck in the last quarter of an hour. */
class Lightning : RadarSource {
    override val name get() = "Lightning"
    override val credit get() = "NOAA"
    override val scale get() = Scale.STRIKES
    override val levels get() = 2..7
    override val grid get() = 128

    override suspend fun moments(web: Web) = timesOf(web.text("$BASE?service=WMS&version=1.3.0&request=GetCapabilities", RadarSource.NEWS * 3), LAYER)
    override suspend fun load(web: Web, moment: Moment, window: MapWindow) = map(web, BASE, LAYER, window, moment.key)?.let { Frame(Keys.strikes.read(it.argb), window, scale) }

    override fun equals(other: Any?) = other is Lightning
    override fun hashCode() = 4

    private companion object {
        const val BASE = "https://nowcoast.noaa.gov/geoserver/lightning_detection/wms"
        const val LAYER = "ldn_lightning_strike_density"
    }
}

/** What [block] has to give, with a second try after a pause; null when that fails as well. */
internal suspend fun <T : Any> twice(failed: (Exception) -> Unit = {}, block: suspend () -> T?): T? {
    for (attempt in 0..1) {
        if (attempt > 0) delay(1500)
        try {
            block()?.let { return it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
    }
    return null
}

/** Runs [block] and turns every failure except giving up into null. */
internal suspend fun <T> orNull(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
