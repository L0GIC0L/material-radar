package com.l0gic0l.materialradar.map

import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.radar.Marks
import com.l0gic0l.materialradar.radar.RadarPalette.blend
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The colors of the map under the radar. */
data class MapColors(
    val dark: Boolean, val land: Int, val water: Int, val wood: Int, val town: Int, val road: Int, val highway: Int,
    val border: Int, val county: Int, val label: Int, val minor: Int, val halo: Int, val sea: Int, val here: Int,
) {
    companion object {
        /** Made of the colors of the app. Little else is colored, so that the radar stands out. */
        fun themed(dark: Boolean, surface: Int, ink: Int, primary: Int): MapColors {
            fun mix(a: Int, b: Int, amount: Double) = blend(a, b, amount)
            val land = if (dark) mix(mix(surface, ink, 0.045), primary, 0.03) else mix(surface, primary, 0.02)
            val water = if (dark) mix(mix(surface, BLACK, 0.45), primary, 0.05) else mix(mix(surface, BLACK, 0.07), primary, 0.13)
            return MapColors(
                dark, land, water, wood = mix(land, if (dark) 0xFF2E7D4F.toInt() else 0xFF5BAE74.toInt(), if (dark) 0.10 else 0.12), town = mix(land, ink, if (dark) 0.05 else 0.045),
                road = mix(land, ink, if (dark) 0.16 else 0.14), highway = mix(land, ink, if (dark) 0.30 else 0.30), border = mix(land, ink, if (dark) 0.52 else 0.55), county = mix(land, ink, 0.22),
                label = mix(land, ink, 0.94), minor = mix(land, ink, 0.72), halo = mix(land, if (dark) BLACK else WHITE, if (dark) 0.35 else 0.5), sea = mix(water, if (dark) mix(primary, ink, 0.4) else primary, 0.5), here = primary,
            )
        }

        fun of(style: MapStyle, dark: Boolean, surface: Int, ink: Int, primary: Int): MapColors = when (style) {
            MapStyle.DARK -> themed(true, 0xFF15181C.toInt(), 0xFFE6E9ED.toInt(), 0xFF8AB4F8.toInt())
            MapStyle.LIGHT -> themed(false, 0xFFF7F8F9.toInt(), 0xFF1C1F23.toInt(), 0xFF2A6FD6.toInt())
            MapStyle.SATELLITE -> themed(true, 0xFF0B0E12.toInt(), WHITE, 0xFF8AB4F8.toInt()).copy(road = 0xFFB8BEC6.toInt(), highway = 0xFFE3D9B8.toInt(), border = WHITE, county = 0xFFB0B8C2.toInt(), label = WHITE, minor = 0xFFE4E7EB.toInt(), halo = BLACK, sea = 0xFFB9D7FF.toInt())
            MapStyle.THEME, MapStyle.TERRAIN -> themed(dark, surface, ink, primary)
        }

        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
    }
}

/** A dot on the map: a saved "place" with its name beside it, where one is ("here"), or what was tapped ("tap"). */
data class Pin(val at: LatLon, val kind: String, val label: String = "")

/**
 * The style of the map as MapLibre reads it. The radar goes right below the layer [ROADS], so that roads, borders
 * and names stay readable; what else is drawn over the map comes from the sources [MARKS], [NIGHT] and [PINS].
 */
object BaseMap {
    const val ROADS = "roads-small"
    const val MARKS = "marks"
    const val NIGHT = "night"
    const val PINS = "pins"
    const val ALERTS = "alerts"
    const val NOTHING = """{"type":"FeatureCollection","features":[]}"""

    /** Whom the map itself has to name. The page about the app has them all in full. */
    fun credit(style: MapStyle): String = "© OpenMapTiles © OpenStreetMap" + when (style) {
        MapStyle.SATELLITE -> ", EOX, Copernicus"
        MapStyle.TERRAIN -> ", Terrain Tiles"
        else -> ""
    }

    /** What the source [PINS] holds. */
    fun pins(pins: List<Pin>): String = buildJsonObject {
        put("type", "FeatureCollection")
        putJsonArray("features") {
            for (p in pins) addJsonObject {
                put("type", "Feature")
                putJsonObject("geometry") { put("type", "Point"); putJsonArray("coordinates") { add(p.at.lon); add(p.at.lat) } }
                putJsonObject("properties") { put("kind", p.kind); put("label", p.label) }
            }
        }
    }.toString()

    /** The style, with [pins] on it from the start: a still map can take none later. */
    fun json(style: MapStyle, c: MapColors, pins: List<Pin> = emptyList()): String {
        fun hex(color: Int) = Marks.hex(color)
        val photo = style == MapStyle.SATELLITE
        val name = """["coalesce",["get","name_en"],["get","name:latin"],["get","name"]]"""
        fun line(id: String, filter: String, color: Int, width: String, from: Double, extra: String = "", source: String = "transportation") =
            """{"id":"$id","type":"line","source":"map","source-layer":"$source","minzoom":$from,"filter":$filter,"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"${hex(color)}","line-width":$width$extra}},"""
        fun fill(id: String, source: String, color: Int, filter: String? = null, opacity: Double = 1.0) =
            """{"id":"$id","type":"fill","source":"map","source-layer":"$source",${filter?.let { "\"filter\":$it," }.orEmpty()}"paint":{"fill-color":"${hex(color)}","fill-opacity":$opacity,"fill-antialias":true}},"""
        fun words(id: String, kind: String, size: String, font: String, color: Int, from: Double, to: Double, extra: String = "") =
            """{"id":"$id","type":"symbol","source":"map","source-layer":"place","minzoom":$from,"maxzoom":$to,"filter":$kind,"layout":{"text-field":$name,"text-font":["Noto Sans $font"],"text-size":$size,"text-max-width":8,"text-padding":6,"symbol-sort-key":["coalesce",["get","rank"],99]$extra},"paint":{"text-color":"${hex(color)}","text-halo-color":"${hex(c.halo)}","text-halo-width":1.4,"text-halo-blur":0.4}},"""

        return buildString {
            append("""{"version":8,"name":"${style.name}","glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf","sources":{"map":{"type":"vector","url":"https://tiles.openfreemap.org/planet"},""")
            if (photo) append(""""photo":{"type":"raster","tiles":["https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg"],"tileSize":256,"maxzoom":13},""")
            if (style == MapStyle.TERRAIN) append(""""heights":{"type":"raster-dem","tiles":["https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"],"encoding":"terrarium","tileSize":256,"maxzoom":11},""")
            append(""""$ALERTS":{"type":"raster","tiles":["$HAZARDS"],"tileSize":512,"maxzoom":10},""")
            append(listOf(NIGHT to NOTHING, MARKS to NOTHING, PINS to pins(pins)).joinToString(",") { (id, data) -> """"$id":{"type":"geojson","data":$data}""" })
            append("""},"layers":[{"id":"land","type":"background","paint":{"background-color":"${hex(if (photo) c.water else c.land)}"}},""")
            if (photo) {
                append("""{"id":"photo","type":"raster","source":"photo","paint":{"raster-saturation":-0.25,"raster-brightness-max":0.82,"raster-fade-duration":150}},""")
            } else {
                append(fill("town", "landuse", c.town, """["match",["get","class"],["residential","commercial","industrial","suburb","neighbourhood"],true,false]"""))
                append(fill("wood", "landcover", c.wood, """["match",["get","class"],["wood","grass","wetland"],true,false]""", if (c.dark) 0.7 else 0.8))
                append(fill("ice", "landcover", blend(c.land, if (c.dark) c.label else 0xFFFFFFFF.toInt(), if (c.dark) 0.12 else 0.8), """["==",["get","class"],"ice"]"""))
                append(fill("water", "water", c.water, """["!=",["get","brunnel"],"tunnel"]"""))
                append(line("rivers", """["!=",["get","brunnel"],"tunnel"]""", c.water, """["interpolate",["linear"],["zoom"],7,0.8,12,2]""", 7.0, source = "waterway"))
            }
            if (style == MapStyle.TERRAIN) append("""{"id":"hills","type":"hillshade","source":"heights","paint":{"hillshade-exaggeration":${if (c.dark) 0.55 else 0.45},"hillshade-shadow-color":"#000000","hillshade-highlight-color":"${if (c.dark) "#5b6470" else "#ffffff"}","hillshade-accent-color":"${hex(c.land)}"}},""")
            append("""{"id":"$NIGHT","type":"fill","source":"$NIGHT","paint":{"fill-color":["get","color"],"fill-opacity":["get","fill"],"fill-antialias":false}},""")

            append(line(ROADS, """["match",["get","class"],["secondary","tertiary","minor"],true,false]""", c.road, """["interpolate",["exponential",1.5],["zoom"],9,0.5,14,4]""", 9.0, if (photo) ""","line-opacity":0.35""" else ""))
            append(line("roads-main", """["match",["get","class"],["trunk","primary"],true,false]""", c.road, """["interpolate",["exponential",1.5],["zoom"],7,0.6,14,6]""", 7.0, if (photo) ""","line-opacity":0.5""" else ""))
            append(line("roads-highway", """["all",["==",["get","class"],"motorway"],["!=",["get","ramp"],1]]""", c.highway, """["interpolate",["exponential",1.5],["zoom"],5,0.7,8,1.3,14,7]""", 5.0, if (photo) ""","line-opacity":0.65""" else ""))
            append(line("border-county", """["all",["match",["get","admin_level"],[5,6],true,false],["!=",["get","maritime"],1]]""", c.county, """["interpolate",["linear"],["zoom"],7,0.5,11,1]""", 7.0, source = "boundary"))
            append(line("border-state", """["all",["match",["get","admin_level"],[3,4],true,false],["!=",["get","maritime"],1]]""", c.border, """["interpolate",["linear"],["zoom"],3,0.6,6,1,10,1.6]""", 2.5, ""","line-opacity":0.8""", source = "boundary"))
            append(line("border-country", """["all",["==",["get","admin_level"],2],["!=",["get","maritime"],1]]""", c.border, """["interpolate",["linear"],["zoom"],1,0.7,5,1.6,10,2.4]""", 0.0, source = "boundary"))

            append("""{"id":"$ALERTS","type":"raster","source":"$ALERTS","layout":{"visibility":"none"},"paint":{"raster-opacity":0.62,"raster-fade-duration":0}},""")
            marks(c)

            append("""{"id":"name-road","type":"symbol","source":"map","source-layer":"transportation_name","minzoom":7,"filter":["all",["==",["get","class"],"motorway"],["has","ref"]],"layout":{"symbol-placement":"line","symbol-spacing":320,"text-field":["case",["==",["get","network"],"us-interstate"],["concat","I-",["get","ref"]],["get","ref"]],"text-font":["Noto Sans Bold"],"text-size":10,"text-rotation-alignment":"viewport","text-padding":12},"paint":{"text-color":"${hex(c.minor)}","text-halo-color":"${hex(c.halo)}","text-halo-width":1.6}},""")
            append("""{"id":"name-sea","type":"symbol","source":"map","source-layer":"water_name","minzoom":2,"filter":["==",["geometry-type"],"Point"],"layout":{"text-field":$name,"text-font":["Noto Sans Italic"],"text-size":["match",["get","class"],"ocean",14,11],"text-max-width":6,"text-letter-spacing":0.08},"paint":{"text-color":"${hex(c.sea)}","text-halo-color":"${hex(c.water)}","text-halo-width":0.8}},""")
            append(words("name-village", """["match",["get","class"],["village","suburb"],true,false]""", """["interpolate",["linear"],["zoom"],10,10.5,14,13]""", "Regular", c.minor, 10.0, 24.0))
            append(words("name-town", """["==",["get","class"],"town"]""", """["interpolate",["linear"],["zoom"],7,10.5,12,14.5]""", "Regular", c.minor, 7.0, 24.0))
            append(words("name-state", """["==",["get","class"],"state"]""", """["interpolate",["linear"],["zoom"],4,10,7,14]""", "Regular", c.minor, 4.0, 7.5, ""","text-transform":"uppercase","text-letter-spacing":0.12"""))
            append(words("name-city", """["==",["get","class"],"city"]""", """["interpolate",["linear"],["zoom"],4,["-",13,["/",["min",["coalesce",["get","rank"],10],10],4]],7,["-",16,["/",["min",["coalesce",["get","rank"],10],12],3]],12,20]""", "Bold", c.label, 3.0, 24.0))
            append(words("name-country", """["==",["get","class"],"country"]""", """["interpolate",["linear"],["zoom"],1,10,5,16]""", "Bold", c.label, 1.0, 5.5, ""","text-letter-spacing":0.06"""))
            pins(c)
            deleteCharAt(length - 1)
            append("]}")
        }
    }

    /** Areas, lines, dots, small pictures and words, each drawn as its own properties say. */
    private fun StringBuilder.marks(c: MapColors) {
        val point = """["==",["geometry-type"],"Point"]"""
        val icon = """["get","icon"]"""
        fun layer(id: String, type: String, filter: String, layout: String, paint: String) = append("""{"id":"$MARKS-$id","type":"$type","source":"$MARKS","filter":$filter,"layout":{$layout},"paint":{$paint}},""")
        layer("fill", "fill", """["==",["geometry-type"],"Polygon"]""", """"fill-sort-key":["get","rank"]""", """"fill-color":["get","color"],"fill-opacity":["get","fill"],"fill-antialias":false""")
        // A dark edge keeps bright lines visible on bright rain.
        val lines = """["all",["!=",["geometry-type"],"Point"],[">",["get","size"],0]"""
        layer("edge", "line", "$lines]", """"line-join":"round","line-sort-key":["get","rank"]""", """"line-color":"#000000","line-opacity":${if (c.dark) 0.55 else 0.4},"line-width":["+",["get","size"],1.6]""")
        layer("line", "line", """$lines,["!",["get","dashed"]]]""", """"line-join":"round","line-sort-key":["get","rank"]""", """"line-color":["get","color"],"line-width":["get","size"]""")
        layer("dashes", "line", """$lines,["get","dashed"]]""", """"line-join":"round","line-sort-key":["get","rank"]""", """"line-color":["get","color"],"line-width":["get","size"],"line-dasharray":[3,2]""")
        layer("pips", "symbol", """["all",["==",["geometry-type"],"LineString"],["!=",$icon,""]]""", """"symbol-placement":"line","symbol-spacing":48,"icon-image":["concat",$icon,["get","color"]],"icon-rotation-alignment":"map","icon-allow-overlap":true,"icon-ignore-placement":true""", "")
        // The small dots along the way of a storm are only noise from afar.
        layer("dots", "circle", """["all",$point,["==",$icon,""]]""", """"circle-sort-key":["get","rank"]""", """"circle-radius":["step",["zoom"],["case",["<",["get","size"],4],0,["get","size"]],6,["get","size"]],"circle-color":["get","color"],"circle-stroke-color":"#000000","circle-stroke-opacity":0.7,"circle-stroke-width":["step",["zoom"],["case",["<",["get","size"],4],0,1],6,1]""")
        val below = """["match",$icon,["PILL","WORDS"]"""
        layer(
            "signs", "symbol", """["all",$point,["any",["!=",$icon,""],["!=",["get","label"],""]]]""",
            """"symbol-sort-key":["-",0,["get","rank"]],"icon-image":["match",$icon,["","WORDS"],"",["concat",$icon,["get","color"]]],"icon-padding":1,"text-field":["get","label"],"text-font":["Noto Sans Bold"],"text-size":$below,["get","size"],11],"text-anchor":$below,"center","top"],"text-offset":$below,["literal",[0,0]],["literal",[0,1.15]]],"text-optional":true,"text-line-height":1.05,"text-padding":2""",
            """"text-color":["match",$icon,"PILL",["get","ink"],["","WORDS"],["get","color"],"${Marks.hex(c.label)}"],"text-halo-color":["match",$icon,"PILL","rgba(0,0,0,0)","WORDS",["get","ink"],"${Marks.hex(c.halo)}"],"text-halo-width":["match",$icon,"PILL",0,1.5]""",
        )
    }

    /** Where one is, the saved places, and the point that was tapped. */
    private fun StringBuilder.pins(c: MapColors) {
        val kind = """["get","kind"]"""
        append("""{"id":"$PINS-glow","type":"circle","source":"$PINS","filter":["==",$kind,"here"],"paint":{"circle-radius":16,"circle-color":"${Marks.hex(c.here)}","circle-opacity":0.22}},""")
        append("""{"id":"$PINS-dot","type":"circle","source":"$PINS","paint":{"circle-radius":["match",$kind,"here",7,"tap",6,4.5],"circle-color":["match",$kind,"tap","#ffffff","${Marks.hex(c.here)}"],"circle-stroke-color":["match",$kind,"tap","#000000","#ffffff"],"circle-stroke-width":["match",$kind,"tap",3,2]}},""")
        append("""{"id":"$PINS-name","type":"symbol","source":"$PINS","filter":["==",$kind,"place"],"layout":{"text-field":["get","label"],"text-font":["Noto Sans Bold"],"text-size":12,"text-anchor":"left","text-offset":[0.8,0],"text-optional":true},"paint":{"text-color":"${Marks.hex(c.label)}","text-halo-color":"${Marks.hex(c.halo)}","text-halo-width":1.6}},""")
    }

    private const val HAZARDS = "https://opengeo.ncep.noaa.gov/geoserver/wwa/hazards/ows?service=WMS&version=1.1.1&request=GetMap&layers=hazards&styles=&bbox={bbox-epsg-3857}&width=512&height=512&srs=EPSG:3857&format=image/png8&transparent=true"
}
