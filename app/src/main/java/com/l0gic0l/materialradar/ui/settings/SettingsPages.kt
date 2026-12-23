package com.l0gic0l.materialradar.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LegendToggle
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LineWeight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.runtime.Composable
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
import com.l0gic0l.materialradar.data.AlertLevel
import com.l0gic0l.materialradar.data.Arrival
import com.l0gic0l.materialradar.data.Backdrop
import com.l0gic0l.materialradar.data.CardId
import com.l0gic0l.materialradar.data.Clock
import com.l0gic0l.materialradar.data.Contrast
import com.l0gic0l.materialradar.data.Corners
import com.l0gic0l.materialradar.data.ForecastModel
import com.l0gic0l.materialradar.data.HapticStrength
import com.l0gic0l.materialradar.data.HourMetric
import com.l0gic0l.materialradar.data.IconShape
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.LIBRARIES
import com.l0gic0l.materialradar.data.LookAhead
import com.l0gic0l.materialradar.data.LoopLength
import com.l0gic0l.materialradar.data.LoopSpeed
import com.l0gic0l.materialradar.data.LoopStep
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.MotionSpeed
import com.l0gic0l.materialradar.data.MotionStyle
import com.l0gic0l.materialradar.data.NumberStyle
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.PaletteStyle
import com.l0gic0l.materialradar.data.Product
import com.l0gic0l.materialradar.data.RadarColors
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.SOURCES
import com.l0gic0l.materialradar.data.SatelliteKind
import com.l0gic0l.materialradar.data.ScreenLock
import com.l0gic0l.materialradar.data.ScreenTransition
import com.l0gic0l.materialradar.data.SkyMotion
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.surprise
import com.l0gic0l.materialradar.ui.radar.MapStyleChoice
import com.l0gic0l.materialradar.ui.radar.OverlayChoice
import com.l0gic0l.materialradar.ui.radar.PaletteChoice
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.work.GadgetApp

/** One setting. The search looks through [title] and [words]. */
internal class SettingRow(val title: String, val words: String, val content: @Composable () -> Unit)

internal class SettingGroup(val title: String?, val rows: List<SettingRow>)

/**
 * One page of Settings: groups of rows, under a [preview] that shows what they do. [turn] is how far
 * round the color wheel the page's colors are from the theme's own.
 */
internal class SettingPage(
    val id: String,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val turn: Float,
    val preview: (@Composable () -> Unit)? = null,
    val groups: List<SettingGroup>,
)

/** A time of day that is picked from a clock. */
internal enum class TimeOf(val title: String, val of: (UiPrefs) -> Int, val set: UiPrefs.(Int) -> UiPrefs) {
    BRIEFING("Briefing at", { it.briefingAt }, { copy(briefingAt = it) }),
    QUIET_FROM("Quiet from", { it.quietFrom }, { copy(quietFrom = it) }),
    QUIET_TO("Quiet until", { it.quietTo }, { copy(quietTo = it) }),
}

/** What the rows ask of the screen they are on: its dialogs, the permissions and other apps. */
internal class SettingsActions(
    val change: (UiPrefs.() -> UiPrefs) -> Unit = {},
    val reset: () -> Unit = {},
    val backUp: () -> Unit = {},
    val restore: () -> Unit = {},
    val pick: (TimeOf) -> Unit = {},
    /** Both do what they are given once Android allows it. */
    val notify: (() -> Unit) -> Unit = { it() },
    val follow: (() -> Unit) -> Unit = { it() },
    val browse: (String) -> Unit = {},
    /** Sends a notification to see and hear. */
    val sample: () -> Unit = {},
    /** Opens what Android has to say about the app's notifications. */
    val sounds: () -> Unit = {},
    /** Puts a widget on the home screen: the radar, or else the forecast. */
    val widget: (radar: Boolean) -> Unit = {},
    /** Sends the weather to the watch without waiting for the next update. */
    val send: () -> Unit = {},
)

private class Rows(private val act: SettingsActions) {
    val list = mutableListOf<SettingRow>()

    fun row(title: String, words: String = "", content: @Composable () -> Unit) {
        list += SettingRow(title, words, content)
    }

    fun switch(title: String, subtitle: String?, icon: ImageVector, on: Boolean, enabled: Boolean = true, change: (UiPrefs.() -> UiPrefs) -> Unit = act.change, set: UiPrefs.(Boolean) -> UiPrefs) =
        row(title, subtitle.orEmpty()) { SwitchRow(title, subtitle, icon, on, enabled) { v -> change { set(v) } } }

    fun <T> choice(
        title: String, icon: ImageVector, options: List<T>, current: T, label: (T) -> String,
        subtitle: String? = null, icons: List<ImageVector>? = null, change: (UiPrefs.() -> UiPrefs) -> Unit = act.change, set: UiPrefs.(T) -> UiPrefs,
    ) = row(title, subtitle.orEmpty() + " " + options.joinToString(" ", transform = label)) {
        ChoiceRow(title, subtitle, icon, options.map(label), options.indexOf(current), icons) { i -> change { set(options[i]) } }
    }

    /** One of the units, or whatever is usual where the phone is from. */
    fun <T : Enum<T>> unit(title: String, icon: ImageVector, options: List<T>, current: T?, label: (T) -> String, set: UiPrefs.(T?) -> UiPrefs) =
        choice(title, icon, listOf<T?>(null) + options, current, { it?.let(label) ?: "Auto" }, set = set)

    fun action(title: String, subtitle: String?, icon: ImageVector, onClick: () -> Unit) = row(title, subtitle.orEmpty()) { ActionRow(title, subtitle, icon, onClick) }

    fun info(title: String, text: String, icon: ImageVector) = row(title, text) { RowFrame(title, text, icon) }

    fun time(what: TimeOf, icon: ImageVector, at: Int, units: Units, enabled: Boolean) = row(what.title, "time clock") { ValueRow(what.title, null, icon, clockWords(at, units), enabled) { act.pick(what) } }
}

internal fun clockWords(minutes: Int, units: Units): String = units.time(java.time.LocalDate.ofEpochDay(0).atStartOfDay(java.time.ZoneOffset.UTC).plusMinutes(minutes.toLong()))

private val REFRESH = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 h", 180 to "3 h", 360 to "6 h")

/** Every page with the current values, built again whenever one of them changes. [updated] says when the weather last came in, and [gadgets] are the apps on the phone that take it for a watch or band. */
internal fun settingsPages(p: UiPrefs, act: SettingsActions, units: Units, version: String, updated: String = "Not yet", gadgets: List<GadgetApp> = emptyList()): List<SettingPage> {
    val r = p.radar
    fun group(title: String? = null, build: Rows.() -> Unit) = SettingGroup(title, Rows(act).apply(build).list)
    fun radar(change: RadarPrefs.() -> RadarPrefs) = act.change { copy(radar = radar.change()) }
    val wallpaper = p.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val still = p.reduceMotion
    return listOf(
        SettingPage(
            "look", "Look", "Themes, colors, shapes and symbols", Icons.Rounded.Palette, 112f, { LookPreview() },
            listOf(
                group("Ready-made looks") {
                    row("Ready-made looks", "theme preset material you sunrise ocean meadow candy storm midnight terminal paper") { LookPresetRow(p) { preset -> act.change { preset.applyTo(this) } } }
                    action("Surprise me", "A look put together by chance", Icons.Rounded.Casino) { act.change { surprise() } }
                },
                group("Color") {
                    choice("Theme", Icons.Rounded.BrightnessMedium, ThemeMode.entries, p.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                        icons = listOf(Icons.Rounded.BrightnessMedium, Icons.Rounded.LightMode, Icons.Rounded.DarkMode)) { copy(theme = it) }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) switch("Dynamic color", "Colors from your wallpaper", Icons.Rounded.Wallpaper, p.dynamicColor) { copy(dynamicColor = it) }
                    row("Accent color", AccentColor.entries.joinToString(" ") { it.label } + " hue") {
                        AccentRow(p.accent, p.customHue, enabled = !wallpaper, onPick = { a -> act.change { copy(accent = a) } }, onHue = { h -> act.change { copy(customHue = h) } })
                    }
                    choice("Palette", Icons.Rounded.ColorLens, PaletteStyle.entries, p.palette, PaletteStyle::label, "How colorful everything is") { copy(palette = it) }
                    switch("Card colors", "Each card's badge in a color of its own", Icons.Rounded.Style, p.cardColors) { copy(cardColors = it) }
                    choice("Contrast", Icons.Rounded.Contrast, Contrast.entries, p.contrast, Contrast::label) { copy(contrast = it) }
                    switch("Pure black", "Black background in the dark theme", Icons.Rounded.InvertColors, p.pureBlack) { copy(pureBlack = it) }
                },
                group("Shapes and symbols") {
                    choice("Weather symbols", Icons.Rounded.WbSunny, IconStyle.entries, p.icons, IconStyle::label) { copy(icons = it) }
                    choice("Large temperature", Icons.Rounded.LineWeight, NumberStyle.entries, p.numbers, NumberStyle::label) { copy(numbers = it) }
                    choice("Corners", Icons.Rounded.RoundedCorner, Corners.entries, p.corners, Corners::label) { copy(corners = it) }
                    choice("Icon shape", Icons.Rounded.Interests, IconShape.entries, p.iconShape, IconShape::label) { copy(iconShape = it) }
                    choice("Background", Icons.Rounded.AutoAwesome, Backdrop.entries, p.backdrop, Backdrop::label, "What moves behind the cards") { copy(backdrop = it) }
                },
                group("Screen") {
                    switch("Keep screen on", "While the app is open", Icons.Rounded.ScreenLockPortrait, p.keepScreenOn) { copy(keepScreenOn = it) }
                    choice("Rotation", Icons.Rounded.ScreenRotation, ScreenLock.entries, p.screenLock, ScreenLock::label) { copy(screenLock = it) }
                },
            ),
        ),
        SettingPage(
            "motion", "Motion", "Speed, springs, the sky and vibration", Icons.Rounded.Animation, 45f, { MotionPreview(p) },
            listOf(
                group("Style") {
                    choice("Movement", Icons.Rounded.Gesture, MotionStyle.entries, p.motion, MotionStyle::label, "Springs that overshoot, or glide to a stop") { copy(motion = it) }
                    choice("Speed", Icons.Rounded.Speed, MotionSpeed.entries, p.motionSpeed, MotionSpeed::label) { copy(motionSpeed = it) }
                    switch("Reduce motion", "Turns off everything that moves only for its looks", Icons.Rounded.Animation, p.reduceMotion) { copy(reduceMotion = it) }
                },
                group("Moments") {
                    choice("Opening a screen", Icons.Rounded.OpenInFull, ScreenTransition.entries, p.transition, ScreenTransition::label) { copy(transition = it) }
                    choice("New numbers", Icons.Rounded.AutoFixHigh, Arrival.entries, p.arrival, Arrival::label) { copy(arrival = it) }
                    if (!still) choice("Sky", Icons.Rounded.WbTwilight, SkyMotion.entries, p.sky, SkyMotion::label, "Rain, snow, clouds and stars above the forecast") { copy(sky = it) }
                },
                group("Touch") { choice("Vibration", Icons.Rounded.Vibration, HapticStrength.entries, p.haptics, HapticStrength::label) { copy(haptics = it) } },
            ),
        ),
        SettingPage(
            "page", "Weather page", "Cards and their order, days, hours and model", Icons.Rounded.Dashboard, -45f,
            groups = listOf(
                group("Forecast") {
                    choice("Days", Icons.Rounded.CalendarMonth, listOf(7, 10, 14), p.days, { "$it days" }) { copy(days = it) }
                    choice("Hours", Icons.Rounded.Schedule, listOf(24, 48, 72), p.hours, { "$it h" }) { copy(hours = it) }
                    choice("Hourly chart", Icons.Rounded.ShowChart, HourMetric.entries, p.metric, HourMetric::label, "What it shows first") { copy(metric = it) }
                    choice("Model", Icons.Rounded.Hub, ForecastModel.entries, p.model, ForecastModel::label, "Whose computer model to follow. Best match picks the most detailed one for each place.") { copy(model = it) }
                },
                group("Cards") {
                    row("Cards and their order", CardId.entries.joinToString(" ") { it.label } + " hide show move") { CardsRow(p, act.change) }
                },
                group("Start") { switch("Start on the radar", "Opens the app on the map instead of the forecast", Icons.Rounded.Radar, p.startOnRadar) { copy(startOnRadar = it) } },
            ),
        ),
        SettingPage(
            "radar", "Radar", "Map, colors, loop and overlays", Icons.Rounded.Radar, 160f, { RadarPreview(r) },
            listOf(
                group("Picture") {
                    choice("What it shows", Icons.Rounded.SettingsInputAntenna, Product.entries, r.product, Product::label, r.product.note) { copy(radar = r.copy(product = it)) }
                    row("Radar colors", RadarColors.entries.joinToString(" ") { it.label } + " palette") {
                        Column { RowFrame("Radar colors", "From drizzle to hail", Icons.Rounded.ColorLens); PaletteChoice(r.colors, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { radar { copy(colors = it) } } }
                    }
                    row("Opacity", "transparent percent") { PercentRow("Opacity", "How much of the map shows through", Icons.Rounded.Opacity, r.opacity, 20..100) { radar { copy(opacity = it) } } }
                    switch("Sharper up close", "Zoomed in, adds what the nearest station sees, four times as fine. Uses more data.", Icons.Rounded.ZoomIn, r.sharp) { copy(radar = r.copy(sharp = it)) }
                    switch("Smooth", "Blends the squares of the radar grid into each other", Icons.Rounded.BlurOn, r.smooth) { copy(radar = r.copy(smooth = it)) }
                    switch("Hide very weak echoes", "Dust, insects and rain that never reaches the ground", Icons.Rounded.FilterAlt, r.hideWeak) { copy(radar = r.copy(hideWeak = it)) }
                    switch("Color scale", "Below the timeline", Icons.Rounded.LegendToggle, r.legend) { copy(radar = r.copy(legend = it)) }
                },
                group("Map") {
                    row("Map style", MapStyle.entries.joinToString(" ") { it.label }) {
                        Column { RowFrame("Map style", null, Icons.Rounded.Map); MapStyleChoice(r.map, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { radar { copy(map = it) } } }
                    }
                    choice("Clouds from space", Icons.Rounded.SatelliteAlt, SatelliteKind.entries, r.satellite, SatelliteKind::label, "Satellite pictures under the radar") { copy(radar = r.copy(satellite = it)) }
                    switch("Turn the map with two fingers", null, Icons.Rounded.RotateRight, r.rotate) { copy(radar = r.copy(rotate = it)) }
                },
                group("Loop") {
                    choice("Past", Icons.Rounded.History, LoopLength.entries, r.length, LoopLength::label) { copy(radar = r.copy(length = it)) }
                    choice("Radar forecast", Icons.Rounded.FastForward, LookAhead.entries, r.ahead, LookAhead::label, "From NOAA's HRRR model, where it covers the map") { copy(radar = r.copy(ahead = it)) }
                    choice("A picture every", Icons.Rounded.Timelapse, LoopStep.entries, r.step, LoopStep::label, "With more of them it is closer to what happened, and loads longer") { copy(radar = r.copy(step = it)) }
                    choice("Loop speed", Icons.Rounded.Speed, LoopSpeed.entries, r.speed, LoopSpeed::label) { copy(radar = r.copy(speed = it)) }
                    switch("Smooth motion", "Moves the storms from one picture to the next, thirty times a second", Icons.Rounded.SlowMotionVideo, r.glide) { copy(radar = r.copy(glide = it)) }
                    switch("Play by itself", "When the radar opens", Icons.Rounded.PlayCircle, r.autoPlay) { copy(radar = r.copy(autoPlay = it)) }
                },
                group("On the map") {
                    row("Overlays", Overlay.entries.joinToString(" ") { "${it.label} ${it.note}" }) {
                        Column { RowFrame("Overlays", "Drawn over the radar", Icons.Rounded.Layers); OverlayChoice(r.overlays, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { radar { copy(overlays = it) } } }
                    }
                },
            ),
        ),
        SettingPage(
            "units", "Units", "Temperature, wind, rain, pressure and the clock", Icons.Rounded.Straighten, -90f, { UnitsPreview() },
            listOf(
                group {
                    unit("Temperature", Icons.Rounded.DeviceThermostat, TempUnit.entries, p.temp, TempUnit::label) { copy(temp = it) }
                    unit("Wind speed", Icons.Rounded.Speed, SpeedUnit.entries, p.speed, SpeedUnit::label) { copy(speed = it) }
                    unit("Rain and snow", Icons.Rounded.WaterDrop, RainUnit.entries, p.rain, { "${it.label} / ${it.snowLabel}".takeIf { _ -> it.label != it.snowLabel } ?: it.label }) { copy(rain = it) }
                    unit("Air pressure", Icons.Rounded.Compress, PressureUnit.entries, p.pressure, PressureUnit::label) { copy(pressure = it) }
                    unit("Distance", Icons.Rounded.Straighten, DistanceUnit.entries, p.distance, DistanceUnit::label) { copy(distance = it) }
                    choice("Clock", Icons.Rounded.Schedule, Clock.entries, p.clock, Clock::label) { copy(clock = it) }
                },
            ),
        ),
        SettingPage(
            "updates", "Updates and alerts", "In the background, on the home screen and on your watch, and what may ring", Icons.Rounded.NotificationsActive, -140f,
            groups = listOf(
                group("In the background") {
                    choice("Update every", Icons.Rounded.Sync, REFRESH.map { it.first }, p.refreshMinutes, { m -> REFRESH.first { it.first == m }.second }, "The forecast. Android may put it off to save the battery.") { copy(refreshMinutes = it) }
                    switch("On Wi-Fi only", "Saves mobile data; warnings then wait for Wi-Fi too", Icons.Rounded.Wifi, p.wifiOnly) { copy(wifiOnly = it) }
                    switch(
                        "Follow me in the background", "Keeps “my location” right while the app is closed", Icons.Rounded.NearMe, p.followInBackground,
                        change = { set -> if (p.followInBackground) act.change(set) else act.follow { act.change(set) } },
                    ) { copy(followInBackground = it) }
                    info("Last update", updated, Icons.Rounded.HourglassBottom)
                    info("Every 15 minutes", "That is how often the app looks for warnings and rain once a notification is on, and for new pictures once a radar widget is on the home screen, whatever is set above.", Icons.Rounded.Timer)
                },
                group("On the home screen") {
                    action("Forecast widget", "The weather now, and as many hours and days as fit", Icons.Rounded.Widgets) { act.widget(false) }
                    action("Radar widget", "The last hour of radar around a place", Icons.Rounded.Radar) { act.widget(true) }
                },
                group("On your watch or band") {
                    for (g in gadgets) switch("Send to ${g.name}", "Your places and their weather after every update, for the watch or band it looks after", Icons.Rounded.Watch, g.id in p.gadgets) { copy(gadgets = if (it) this.gadgets + g.id else this.gadgets - g.id) }
                    if (gadgets.any { it.id in p.gadgets }) action("Send now", "Most watches show the first of your places", Icons.AutoMirrored.Rounded.Send, act.send)
                    if (gadgets.isEmpty()) action("Gadgetbridge", "Not on this phone. That free app looks after watches and bands of many makers, and can show them the weather from here.", Icons.Rounded.Watch) { act.browse("https://gadgetbridge.org") }
                    action("Material Radar for Wear OS", "An app of its own for watches with Wear OS 3 or later. It has the radar as well, and needs no phone.", Icons.Rounded.Watch) { act.browse("https://github.com/L0GIC0L/material-radar/releases/latest") }
                },
                group("Notifications") {
                    choice(
                        "Weather warnings", Icons.Rounded.Warning, AlertLevel.entries, p.alertLevel, AlertLevel::label, "From the National Weather Service, for your places in the US",
                        change = { set -> if (p.set().alertLevel == AlertLevel.OFF) act.change(set) else act.notify { act.change(set) } },
                    ) { copy(alertLevel = it) }
                    switch("Rain soon", "When rain or snow is about to reach your first place", Icons.Rounded.Umbrella, p.rainSoon, change = { set -> if (p.rainSoon) act.change(set) else act.notify { act.change(set) } }) { copy(rainSoon = it) }
                    switch("Daily briefing", "The day in two sentences; in the evening, the next one", Icons.Rounded.WbTwilight, p.briefing, change = { set -> if (p.briefing) act.change(set) else act.notify { act.change(set) } }) { copy(briefing = it) }
                    time(TimeOf.BRIEFING, Icons.Rounded.Schedule, p.briefingAt, units, p.briefing)
                    action("Send a sample", "To see and hear what they are like", Icons.Rounded.Notifications) { act.notify(act.sample) }
                    action("Sounds", "Each kind can have its own, in the settings of Android", Icons.Rounded.MusicNote, act.sounds)
                },
                group("At night") {
                    switch("Quiet hours", "Only extreme warnings may ring", Icons.Rounded.Bedtime, p.quiet) { copy(quiet = it) }
                    time(TimeOf.QUIET_FROM, Icons.Rounded.DarkMode, p.quietFrom, units, p.quiet)
                    time(TimeOf.QUIET_TO, Icons.Rounded.LightMode, p.quietTo, units, p.quiet)
                },
                group {
                    info("Do not rely on this app alone", "Its warnings can come late, or not at all. Leave the emergency alerts of your phone switched on.", Icons.Rounded.Info)
                },
            ),
        ),
        SettingPage(
            "data", "Backup and reset", "Keep your setup, or start afresh", Icons.Rounded.SettingsBackupRestore, 80f,
            groups = listOf(
                group("Backup") {
                    action("Back up", "Places and settings, in one file", Icons.Rounded.FileUpload, act.backUp)
                    action("Restore", "Puts back everything from a backup file", Icons.Rounded.FileDownload, act.restore)
                },
                group("Start afresh") { action("Reset settings", "Everything in Settings back to its default. Your places stay.", Icons.Rounded.SettingsBackupRestore, act.reset) },
            ),
        ),
        SettingPage(
            "about", "About", "Version, privacy and where the weather comes from", Icons.Rounded.Info, 20f, { AboutPreview() },
            listOf(
                group {
                    info("Material Radar $version", "Weather and radar without ads, accounts or tracking.", Icons.Rounded.Radar)
                    info("Privacy", "The app asks the services below for weather and map pictures, and nobody else for anything. They see the place, rounded to about a kilometer, and the part of the map on the screen. Everything else stays on the phone, unless you have the weather sent to a watch, and in its backup if it has one.", Icons.Rounded.Lock)
                    action("Source code", "github.com/L0GIC0L/material-radar, under the GNU General Public License 3", Icons.Rounded.Code) { act.browse("https://github.com/L0GIC0L/material-radar") }
                },
                group("Weather and maps") { for (s in SOURCES) action(s.name, s.gives, Icons.Rounded.Public) { act.browse(s.url) } },
                group("Built with") { for (s in LIBRARIES) action(s.name, s.gives, Icons.Rounded.Code) { act.browse(s.url) } },
            ),
        ),
    )
}
