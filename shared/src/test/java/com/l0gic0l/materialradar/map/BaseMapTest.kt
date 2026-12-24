package com.l0gic0l.materialradar.map

import android.graphics.Bitmap
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.data.StateJson
import com.l0gic0l.materialradar.radar.Keys
import com.l0gic0l.materialradar.radar.Marks
import com.l0gic0l.materialradar.radar.MapWindow
import com.l0gic0l.materialradar.radar.Frame
import com.l0gic0l.materialradar.radar.Overlays
import com.l0gic0l.materialradar.radar.Painter
import com.l0gic0l.materialradar.radar.Pixels
import com.l0gic0l.materialradar.radar.RadarPalette
import com.l0gic0l.materialradar.radar.Scale
import com.l0gic0l.materialradar.radar.Sign
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.radar.TypeMap
import com.l0gic0l.materialradar.radar.Wording
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class BaseMapTest {
    private val dark = Triple(0xFF141318.toInt(), 0xFFE6E0E9.toInt(), 0xFFD0BCFF.toInt())
    private val light = Triple(0xFFFEF7FF.toInt(), 0xFF1D1B20.toInt(), 0xFF6750A4.toInt())

    /** Also leaves them in build/map, where scripts/map/preview.mjs draws them in a browser. */
    private val out = File("build/map").apply { mkdirs() }

    @Test fun everyStyleIsWhole() {
        for (style in MapStyle.entries) for (night in listOf(true, false)) {
            val (surface, ink, primary) = if (night) dark else light
            val text = BaseMap.json(style, MapColors.of(style, night, surface, ink, primary))
            val json = StateJson.parseToJsonElement(text).jsonObject
            val sources = json.getValue("sources").jsonObject.keys
            val layers = json.getValue("layers").jsonArray.map { it.jsonObject }
            val ids = layers.map { it.getValue("id").jsonPrimitive.content }
            assertEquals("each layer once", ids.size, ids.toSet().size)
            for (l in layers.drop(1)) assertTrue("$style ${l["id"]}", l.getValue("source").jsonPrimitive.content in sources)
            // The radar covers land and water, but neither roads nor borders nor names.
            val radar = ids.indexOf(BaseMap.ROADS)
            assertTrue(ids.indexOf(if (style == MapStyle.SATELLITE) "photo" else "water") in 0 until radar)
            for (above in listOf("border-state", "name-city", "marks-fill", "marks-signs", "pins-dot")) assertTrue(above, ids.indexOf(above) > radar)
            File(out, "${style.name.lowercase()}-${if (night) "dark" else "light"}.json").writeText(text)
        }
    }

    /** The name of a city must not lie under the dot that marks it. The name of the pin comes first, and stands beside. */
    @Test fun aStillMapHasItsPinsFromTheStart() {
        val colors = MapColors.of(MapStyle.THEME, false, light.first, light.second, light.third)
        fun pins(vararg pins: Pin) = StateJson.parseToJsonElement(BaseMap.json(MapStyle.THEME, colors, pins.toList())).jsonObject.getValue("sources").jsonObject.getValue(BaseMap.PINS).jsonObject.getValue("data").jsonObject.getValue("features").jsonArray
        assertEquals(0, pins().size)
        val pin = pins(Pin(LatLon(47.56, -52.71), "place", "St. \"John's\"")).single().jsonObject
        assertEquals("[-52.71,47.56]", pin.getValue("geometry").jsonObject.getValue("coordinates").toString())
        assertEquals("St. \"John's\"", pin.getValue("properties").jsonObject.getValue("label").jsonPrimitive.content)
        assertEquals("place", pin.getValue("properties").jsonObject.getValue("kind").jsonPrimitive.content)
    }

    @Test fun namesAreReadable() {
        fun luminance(c: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (s, w) -> ((c shr s and 255) / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) } * w }
        fun contrast(a: Int, b: Int) = listOf(luminance(a), luminance(b)).sorted().let { (l, h) -> (h + 0.05) / (l + 0.05) }
        for (style in MapStyle.entries) for ((night, t) in listOf(true to dark, false to light)) {
            val c = MapColors.of(style, night, t.first, t.second, t.third)
            assertTrue("$style label ${contrast(c.label, c.halo)}", contrast(c.label, c.halo) >= 7)
            assertTrue("$style minor ${contrast(c.minor, c.halo)}", contrast(c.minor, c.halo) >= 4.5)
            assertTrue("$style land and water", contrast(c.land, c.water) >= 1.1)
        }
    }

    @Test fun signs() {
        for (s in Sign.entries - Sign.WORDS) {
            val b = Signs.picture(s, 0xFFFFD740.toInt(), 2f)
            val pixels = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            assertTrue("$s is drawn", pixels.count { it ushr 24 > 128 } > 20)
        }
        val words = Wording(Units.forLocale(Locale.US, false), ZoneId.of("America/New_York"), Instant.parse("2026-12-23T00:15:00Z"))
        fun read(name: String) = javaClass.getResource("/overlays/$name")!!.readText()
        val marks = Overlays.outlook(read("outlook.json"), words) + Overlays.watches(read("watches.json"), words) + Overlays.warnings(read("warnings.json"), words) +
            Overlays.fronts(read("fronts.txt"), words) + Overlays.cells(read("cells.json")).flatMap { Overlays.storm(it, null, words) } + Overlays.reports(read("reports.json"), words) +
            Overlays.stations(read("metar.json"), words) + Overlays.storms(read("storms.json"), words) + Overlays.quakes(read("quakes.json"), words)
        File(out, "marks.json").writeText(Marks.geoJson(marks))
        File(out, "signs").mkdirs()
        for ((s, c) in marks.mapNotNull { m -> m.icon?.let { it to m.color } }.toSet() - marks.filter { it.icon == Sign.WORDS }.map { Sign.WORDS to it.color }.toSet()) save(Signs.picture(s, c, 2f), "signs/${s.name}${Marks.hex(c).replace('#', '_')}.png")
    }

    @Test fun radarPictures() {
        fun read(name: String) = Pixels.decode(javaClass.getResource("/radar/$name.png")!!.readBytes())!!
        val dbz = read("noaa_dbz")
        val type = read("noaa_type")
        val typed = TypeMap.merge(Keys.noaa.read(dbz.argb), dbz.width, dbz.height, Keys.noaaType.read(type.argb), type.width, type.height)
        val window = MapWindow(7, 30 * 256, 51 * 256, dbz.width, dbz.height)
        for (colors in RadarColors.entries) {
            val pixels = IntArray(typed.size)
            Painter.paint(Frame(typed, window, Scale.TYPED), RadarPalette.of(colors, Scale.TYPED, Tones(dark.third, 0xFFEFB8C8.toInt(), 0xFFF2B8B5.toInt(), true), true), true, pixels)
            save(Bitmap.createBitmap(pixels, window.width, window.height, Bitmap.Config.ARGB_8888), "radar-${colors.name.lowercase()}.png")
            assertTrue(pixels.count { it ushr 24 > 0 } > 2000)
        }
        File(out, "radar.json").writeText("[${window.west},${window.south},${window.east},${window.north}]")
    }

    private fun save(b: Bitmap, name: String) = File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
