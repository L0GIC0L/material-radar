package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.DistanceUnit
import com.l0gic0l.materialradar.core.PressureUnit
import com.l0gic0l.materialradar.core.RainUnit
import com.l0gic0l.materialradar.core.SpeedUnit
import com.l0gic0l.materialradar.core.TempUnit
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.ui.theme.ThemeMode
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * How everything is stored. Fields still at their default are left out, and a value this version does
 * not know, such as a choice added by a newer one, falls back to the default instead of failing.
 */
val StateJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    coerceInputValues = true
}

/** The cards of the weather page, in the order they start in. */
enum class CardId(val label: String) {
    RAIN("Rain in the next hours"), HOURLY("Hour by hour"), DAILY("Next days"), RADAR("Radar"), DETAILS("Wind, humidity and more"),
    AIR("Air quality"), SUN("Sun and moon"), ACTIVITIES("Good for"), MODELS("Forecast models"),
}

/** What the hourly chart shows. */
enum class HourMetric(val label: String) {
    TEMPERATURE("Temperature"), RAIN("Rain"), WIND("Wind"), HUMIDITY("Humidity"), UV("UV"), CLOUD("Clouds"), PRESSURE("Pressure"),
}

/** Whose computer model the forecast comes from. */
enum class ForecastModel(val label: String, val api: String) {
    BEST("Best match", "best_match"), ECMWF("ECMWF", "ecmwf_ifs025"), GFS("GFS", "gfs_seamless"), ICON("ICON", "icon_seamless"), GEM("GEM", "gem_seamless"),
}

enum class Clock(val label: String) { AUTO("Auto"), H12("12-hour"), H24("24-hour") }

/** Which weather warnings are sent as notifications. */
enum class AlertLevel(val label: String) { OFF("Off"), EXTREME("Extreme"), SEVERE("Severe"), ALL("All") }

@Serializable
data class UiPrefs(
    // Look
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Black backgrounds in the dark theme. */
    val pureBlack: Boolean = false,
    val accent: AccentColor = AccentColor.BLUE,
    /** Degrees the default palette is turned by when [accent] is CUSTOM. */
    val customHue: Float = 0f,
    val palette: PaletteStyle = PaletteStyle.VIBRANT,
    val contrast: Contrast = Contrast.NORMAL,
    val corners: Corners = Corners.ROUND,
    val iconShape: IconShape = IconShape.MIXED,
    val numbers: NumberStyle = NumberStyle.MEDIUM,
    val icons: IconStyle = IconStyle.COLORFUL,
    /** Each card's badge in a color of its own. */
    val cardColors: Boolean = true,
    val backdrop: Backdrop = Backdrop.GLOW,
    val keepScreenOn: Boolean = false,
    val screenLock: ScreenLock = ScreenLock.AUTO,

    // Motion
    val motion: MotionStyle = MotionStyle.BOUNCY,
    val motionSpeed: MotionSpeed = MotionSpeed.NORMAL,
    val transition: ScreenTransition = ScreenTransition.GROW,
    val arrival: Arrival = Arrival.POP,
    val sky: SkyMotion = SkyMotion.FULL,
    /** Turns off everything that moves only for its looks. */
    val reduceMotion: Boolean = false,
    val haptics: HapticStrength = HapticStrength.MEDIUM,

    // Weather page
    /** The order the person put the cards in; read it through [shownCards]. */
    val cards: List<CardId> = CardId.entries,
    val hiddenCards: Set<CardId> = emptySet(),
    val days: Int = 14,
    val hours: Int = 48,
    val metric: HourMetric = HourMetric.TEMPERATURE,
    val model: ForecastModel = ForecastModel.BEST,
    /** Opens the app on the radar instead of the weather. */
    val startOnRadar: Boolean = false,

    // Units; null is what the phone's region uses
    val temp: TempUnit? = null,
    val speed: SpeedUnit? = null,
    val pressure: PressureUnit? = null,
    val rain: RainUnit? = null,
    val distance: DistanceUnit? = null,
    val clock: Clock = Clock.AUTO,

    // Alerts and updates
    /** Minutes between background updates; 0 turns them off. */
    val refreshMinutes: Int = 30,
    val wifiOnly: Boolean = false,
    /** Looks up the phone's place during background updates too. */
    val followInBackground: Boolean = false,
    val alertLevel: AlertLevel = AlertLevel.OFF,
    val rainSoon: Boolean = false,
    val briefing: Boolean = false,
    /** Minutes after midnight. */
    val briefingAt: Int = 7 * 60,
    val quiet: Boolean = true,
    val quietFrom: Int = 22 * 60,
    val quietTo: Int = 7 * 60,
    /** The apps that get the weather for a watch or band, by their package names. */
    val gadgets: Set<String> = emptySet(),

    val radar: RadarPrefs = RadarPrefs(),
) {
    val accentHue get() = if (accent == AccentColor.CUSTOM) customHue else accent.hueShift

    /** Every card once, in the chosen order: a card added by an update goes to the end. */
    val orderedCards: List<CardId> get() = (cards + CardId.entries).distinct()
    val shownCards: List<CardId> get() = orderedCards.filter { it !in hiddenCards }

    fun units(locale: Locale, phone24: Boolean): Units {
        val base = Units.forLocale(locale, when (clock) { Clock.AUTO -> phone24; Clock.H12 -> false; Clock.H24 -> true })
        return base.copy(temp = temp ?: base.temp, speed = speed ?: base.speed, pressure = pressure ?: base.pressure, rain = rain ?: base.rain, distance = distance ?: base.distance)
    }
}
