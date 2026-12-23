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
    ALERTS("All alerts", "Winter storms, floods, wind, heat: every county with an alert"),
    CELLS("Storm tracks", "Where each storm is heading in the next hour"),
    LIGHTNING("Lightning", "Strikes in the last 15 minutes"),
    WIND("Wind", "Moving air, as particles"),
    STATIONS("Temperatures", "Measured at airports"),
    REPORTS("Storm reports", "Hail, wind, tornadoes and snow in the last day"),
    OUTLOOK("Storm outlook", "Severe weather risk for today"),
    FRONTS("Fronts", "Fronts, highs and lows"),
    TROPICAL("Hurricanes", "Tracks and forecast cones"),
    QUAKES("Earthquakes", "Magnitude 2.5 and up in the last day"),
    FIRES("Wildfires", "Active fires in the US"),
    AVIATION("Aviation", "SIGMETs: turbulence, ice, storms"),
    SITES("Radar stations", "Tap one to see through it"),
    NIGHT("Day and night", "Where the sun is down"),
}

enum class LoopLength(val label: String, val minutes: Int) { SHORT("30 min", 30), HOUR("1 h", 60), TWO("2 h", 120) }

/** Minutes between frames; more frames move more smoothly and load longer. */
enum class LoopStep(val label: String, val minutes: Int) { FINE("2 min", 2), NORMAL("5 min", 5), COARSE("10 min", 10) }

enum class LookAhead(val label: String, val hours: Int) { OFF("Off", 0), SHORT("3 h", 3), MEDIUM("6 h", 6), LONG("18 h", 18) }

enum class LoopSpeed(val label: String, val framesPerSecond: Float) { SLOW("Slow", 5f), NORMAL("Normal", 9f), FAST("Fast", 16f) }

@Serializable
data class RadarPrefs(
    val map: MapStyle = MapStyle.THEME,
    val product: Product = Product.TYPE,
    val colors: RadarColors = RadarColors.VIVID,
    /** Percent. */
    val opacity: Int = 85,
    /** Blends the squares of the radar grid into each other. */
    val smooth: Boolean = true,
    /** Leaves out echoes too weak to be rain. */
    val hideWeak: Boolean = true,
    val length: LoopLength = LoopLength.HOUR,
    val step: LoopStep = LoopStep.NORMAL,
    val ahead: LookAhead = LookAhead.MEDIUM,
    val speed: LoopSpeed = LoopSpeed.NORMAL,
    val autoPlay: Boolean = true,
    val satellite: SatelliteKind = SatelliteKind.OFF,
    val overlays: Set<Overlay> = setOf(Overlay.WARNINGS),
    val legend: Boolean = true,
    val rotate: Boolean = false,
)

/** The color scales of the radar; the colors themselves are in [com.l0gic0l.materialradar.radar.RadarPalette]. */
enum class RadarColors(val label: String) { VIVID("Vivid"), CLASSIC("Classic"), THEME("Theme"), OCEAN("Ocean"), CLEAR("Color-blind safe"), GRAY("Gray") }
