package com.l0gic0l.materialradar.data

import kotlinx.serialization.Serializable

/** How the map under the radar looks. */
enum class MapStyle(val label: String) { THEME("Theme"), DARK("Dark"), LIGHT("Light"), SATELLITE("Satellite"), TERRAIN("Terrain") }

/** What the radar mosaic shows. */
enum class Product(val label: String, val note: String) {
    TYPE("Rain & snow", "Radar echoes, colored by what falls"),
    REFLECTIVITY("Reflectivity", "Strength of the echo at the lowest height"),
    COMPOSITE("Composite", "Strongest echo at any height"),
    TOPS("Storm tops", "How high the echoes reach"),
}

/** Clouds seen from space, under the radar. */
enum class SatelliteKind(val label: String) { OFF("Off"), INFRARED("Infrared"), VISIBLE("Visible"), VAPOR("Water vapor") }

/** Things drawn over the map. */
enum class Overlay(val label: String, val note: String) {
    WARNINGS("Warnings", "Tornado, storm and flood warnings"),
    ALERTS("All alerts", "Snow, floods, wind and heat"),
    CELLS("Storm tracks", "Paths for the next hour"),
    LIGHTNING("Lightning", "Strikes in the last 15 minutes"),
    WIND("Wind", "Moving air, as particles"),
    STATIONS("Temperatures", "Measured at airports"),
    REPORTS("Storm reports", "Hail, wind and snow of the last day"),
    OUTLOOK("Storm outlook", "Severe weather risk for today"),
    FRONTS("Fronts", "Fronts, highs and lows"),
    TROPICAL("Hurricanes", "Tracks and forecast cones"),
    QUAKES("Earthquakes", "The last day, from magnitude 2.5"),
    FIRES("Wildfires", "Active fires in the US"),
    AVIATION("Aviation", "Turbulence, ice and storm areas"),
    SITES("Radar stations", "Tap one to look through it"),
    NIGHT("Day and night", "Where the sun is down"),
}

enum class LoopLength(val label: String, val minutes: Int) { SHORT("30 min", 30), HOUR("1 h", 60), TWO("2 h", 120) }

/** Minutes between frames; with more of them a loop is closer to what happened, and loads longer. */
enum class LoopStep(val label: String, val minutes: Int) { FINE("2 min", 2), NORMAL("5 min", 5), COARSE("10 min", 10) }

enum class LookAhead(val label: String, val hours: Int) { OFF("Off", 0), SHORT("3 h", 3), MEDIUM("6 h", 6), LONG("18 h", 18) }

/** How many steps of five minutes go by in a second. */
enum class LoopSpeed(val label: String, val pace: Float) { SLOW("Slow", 3f), NORMAL("Normal", 6f), FAST("Fast", 12f) }

@Serializable
data class RadarPrefs(
    val map: MapStyle = MapStyle.THEME,
    val product: Product = Product.TYPE,
    val colors: RadarColors = RadarColors.VIVID,
    /** Percent. */
    val opacity: Int = 85,
    /** Close up, lays the scans of the nearest station into the mosaic. */
    val sharp: Boolean = true,
    /** Blends the squares of the radar grid into each other. */
    val smooth: Boolean = true,
    /** Leaves out echoes too weak to be rain. */
    val hideWeak: Boolean = true,
    val length: LoopLength = LoopLength.HOUR,
    val step: LoopStep = LoopStep.NORMAL,
    val ahead: LookAhead = LookAhead.MEDIUM,
    val speed: LoopSpeed = LoopSpeed.NORMAL,
    /** Moves storms from one picture to the next, instead of hopping between the two. */
    val glide: Boolean = true,
    val autoPlay: Boolean = true,
    val satellite: SatelliteKind = SatelliteKind.OFF,
    val overlays: Set<Overlay> = setOf(Overlay.WARNINGS),
    val legend: Boolean = true,
    val rotate: Boolean = false,
)

/** The color scales of the radar; the colors themselves are in [com.l0gic0l.materialradar.radar.RadarPalette]. */
enum class RadarColors(val label: String) { VIVID("Vivid"), CLASSIC("Classic"), THEME("Theme"), OCEAN("Ocean"), CLEAR("Color-blind safe"), GRAY("Gray") }
