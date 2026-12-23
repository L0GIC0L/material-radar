package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.DistanceUnit
import com.l0gic0l.materialradar.core.PressureUnit
import com.l0gic0l.materialradar.core.RainUnit
import com.l0gic0l.materialradar.core.SpeedUnit
import com.l0gic0l.materialradar.core.TempUnit
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.AccentColor
import com.l0gic0l.materialradar.data.Clock
import com.l0gic0l.materialradar.data.ForecastModel
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopSpeed
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.MotionStyle
import com.l0gic0l.materialradar.data.NumberStyle
import com.l0gic0l.materialradar.data.PaletteStyle
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.SkyMotion
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.schemeOf
import com.l0gic0l.materialradar.ui.weather.WeatherIcon

/** One answer to a question of the settings, with a small [sample] of what it looks like. */
internal class Answer(val label: String, val about: String? = null, val sample: (@Composable () -> Unit)? = null, val given: UiPrefs.() -> Boolean, val give: UiPrefs.() -> UiPrefs)

private fun <T> answers(all: Iterable<T>, label: (T) -> String, get: UiPrefs.() -> T, set: UiPrefs.(T) -> UiPrefs, about: (T) -> String? = { null }, sample: ((T) -> (@Composable () -> Unit))? = null) =
    all.map { v -> Answer(label(v), about(v), sample?.invoke(v), { get() == v }) { set(v) } }

/** Units can be left to the watch's region, which is null. */
private fun <T : Any> units(all: List<T>, label: (T) -> String, get: UiPrefs.() -> T?, set: UiPrefs.(T?) -> UiPrefs) = answers(listOf(null) + all, { if (it == null) AUTO else label(it) }, get, set)

private fun <T> radar(all: Iterable<T>, label: (T) -> String, get: RadarPrefs.() -> T, set: RadarPrefs.(T) -> RadarPrefs, about: (T) -> String? = { null }) =
    answers(all, label, { radar.get() }, { copy(radar = radar.set(it)) }, about)

private const val AUTO = "Auto"

/** The colors of the watch face, where the watch gives them away, and the app's own. */
private fun accents(face: Boolean): List<Answer> = (if (face) listOf(Answer("Watch face", null, null, { dynamicColor }) { copy(dynamicColor = true) }) else emptyList()) +
    (AccentColor.entries - AccentColor.CUSTOM).map { a -> Answer(a.label, null, { Dot(a) }, { accent == a && !(face && dynamicColor) }) { copy(dynamicColor = false, accent = a) } }

@Composable
private fun Dot(accent: AccentColor) {
    val prefs = LocalPrefs.current
    val color = remember(prefs, accent) { schemeOf(prefs.copy(dynamicColor = false, accent = accent), systemDark = true).primary }
    Box(Modifier.size(22.dp).background(color, CircleShape))
}

@Composable
private fun Symbols(style: IconStyle) = CompositionLocalProvider(LocalPrefs provides LocalPrefs.current.copy(icons = style)) { WeatherIcon(80, true, size = 26.dp) }

/**
 * The questions of the settings that have more than two answers. Each opens on a page of its own. [auto] is what
 * the answer that leaves it to the watch comes to.
 */
internal enum class Choices(val title: String, val icon: ImageVector, val note: String? = null, private val auto: ((Units) -> String)? = null, private val list: (Boolean) -> List<Answer>) {
    TEMPERATURE("Temperature", Icons.Rounded.Thermostat, null, { it.temp.label }, { units(TempUnit.entries, { it.label }, { temp }, { copy(temp = it) }) }),
    WIND("Wind", Icons.Rounded.Air, null, { it.speed.label }, { units(SpeedUnit.entries, { it.label }, { speed }, { copy(speed = it) }) }),
    RAIN("Rain", Icons.Rounded.Umbrella, null, { it.rain.label }, { units(RainUnit.entries, { it.label }, { rain }, { copy(rain = it) }) }),
    PRESSURE("Pressure", Icons.Rounded.Compress, null, { it.pressure.label }, { units(PressureUnit.entries, { it.label }, { pressure }, { copy(pressure = it) }) }),
    DISTANCE("Distance", Icons.Rounded.Straighten, null, { it.distance.label }, { units(DistanceUnit.entries, { it.label }, { distance }, { copy(distance = it) }) }),
    CLOCK("Clock", Icons.Rounded.Schedule, null, { if (it.h24) Clock.H24.label else Clock.H12.label }, { answers(Clock.entries, { it.label }, { clock }, { copy(clock = it) }) }),

    ACCENT("Accent color", Icons.Rounded.Palette, list = ::accents),
    PALETTE("Colors", Icons.Rounded.Tonality, list = { answers(PaletteStyle.entries, { it.label }, { palette }, { copy(palette = it) }) }),
    SYMBOLS("Weather symbols", Icons.Rounded.Cloud, list = { answers(IconStyle.entries, { it.label }, { icons }, { copy(icons = it) }, sample = { { Symbols(it) } }) }),
    NUMBERS("Large numbers", Icons.Rounded.Title, list = { answers(NumberStyle.entries, { it.label }, { numbers }, { copy(numbers = it) }) }),
    SKY("Sky", Icons.Rounded.WbSunny, "What moves behind the weather", list = { answers(SkyMotion.entries, { it.label }, { sky }, { copy(sky = it) }) }),
    MOTION("Motion", Icons.Rounded.Animation, list = { answers(MotionStyle.entries, { it.label }, { motion }, { copy(motion = it) }) }),

    UPDATE("Update every", Icons.Rounded.Sync, "For tiles and complications. To save the battery the watch may take longer.", list = { answers(UPDATES.keys, { UPDATES.getValue(it) }, { refreshMinutes }, { copy(refreshMinutes = it) }) }),
    MODEL("Forecast model", Icons.Rounded.QueryStats, list = { answers(ForecastModel.entries, { it.label }, { model }, { copy(model = it) }) }),

    MAP("Map", Icons.Rounded.Map, list = { radar(MapStyle.entries, { it.label }, { map }, { copy(map = it) }) }),
    SHOWS("Shows", Icons.Rounded.Radar, list = { radar(Product.entries, { it.label }, { product }, { copy(product = it) }, { it.note }) }),
    ECHOES("Radar colors", Icons.Rounded.Palette, list = { radar(RadarColors.entries, { it.label }, { colors }, { copy(colors = it) }) }),
    CLOUDS("Clouds", Icons.Rounded.SatelliteAlt, "Seen from space, under the radar", list = { radar(SatelliteKind.entries, { it.label }, { satellite }, { copy(satellite = it) }) }),
    PAST("Past", Icons.Rounded.History, list = { radar(LoopLength.entries, { it.label }, { length }, { copy(length = it) }) }),
    AHEAD("Forecast", Icons.Rounded.FastForward, "The United States only", list = { radar(LookAhead.entries, { it.label }, { ahead }, { copy(ahead = it) }) }),
    STEP("A picture every", Icons.Rounded.Timelapse, "With more of them it is closer to what happened, and loads longer", list = { radar(LoopStep.entries, { it.label }, { step }, { copy(step = it) }) }),
    SPEED("Speed", Icons.Rounded.Speed, list = { radar(LoopSpeed.entries, { it.label }, { speed }, { copy(speed = it) }) });

    /** [face] says whether the watch gives away the colors of its face. */
    fun answers(face: Boolean) = list(face)

    /** What is chosen now. */
    fun now(prefs: UiPrefs, units: Units, face: Boolean): String? {
        val label = answers(face).firstOrNull { it.given(prefs) }?.label
        return if (label == AUTO && auto != null) "$AUTO, ${auto.invoke(units)}" else label
    }

    companion object {
        val UNITS = listOf(TEMPERATURE, WIND, RAIN, PRESSURE, DISTANCE, CLOCK)
        val LOOK = listOf(ACCENT, PALETTE, SYMBOLS, NUMBERS, SKY, MOTION)
        val RADAR = listOf(MAP, SHOWS, ECHOES, PAST, AHEAD, STEP, SPEED, CLOUDS)
    }
}

/** Minutes between updates while the app is closed. */
private val UPDATES = mapOf(30 to "30 minutes", 60 to "1 hour", 120 to "2 hours", 240 to "4 hours", 0 to "Never")
