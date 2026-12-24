package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.LatLon
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/** Where the radar map was left. */
@Serializable
data class Camera(val at: LatLon, val zoom: Double)

/** How much of the land around its place a radar widget shows. */
enum class Reach(val label: String, val zoom: Double) { NEAR("Near", 8.0), REGION("Region", 6.7), WIDE("Wide", 5.4) }

/** How a widget on the home screen was set up. */
@Serializable
data class WidgetSetup(
    /** The id of its place; null for whichever comes first in the list. */
    val place: String? = null,
    /** The colors of the theme instead of the sky. */
    val plain: Boolean = false,
    /** The radar plays its last hour instead of showing the newest picture alone. */
    val loop: Boolean = true,
    val reach: Reach = Reach.REGION,
)

/** Everything the person set up. */
@Serializable
data class AppState(
    val prefs: UiPrefs = UiPrefs(),
    val places: List<Place> = emptyList(),
    /** Where the phone is, while that is followed. */
    val here: Place? = null,
    val selected: String? = null,
    val camera: Camera? = null,
    /** By the number the phone gave each widget. */
    val widgets: Map<Int, WidgetSetup> = emptyMap(),
) {
    /** The pages of the weather screen, from left to right. */
    val pages: List<Place> get() = listOfNotNull(here) + places
    val current: Place? get() = pages.firstOrNull { it.id == selected } ?: pages.firstOrNull()

    /** The place a widget shows. When that was taken off the list, it goes on with the first. */
    fun placeOf(widget: WidgetSetup): Place? = pages.firstOrNull { it.id == widget.place } ?: pages.firstOrNull()

    /** With the widgets of these numbers; what is known about them already stays. */
    fun withWidgets(new: List<Int>): AppState = copy(widgets = new.associateWith { WidgetSetup() } + widgets)
    fun withoutWidgets(gone: List<Int>): AppState = copy(widgets = widgets - gone.toSet())

    /** On a new phone the widgets get new numbers. */
    fun renumbered(before: List<Int>, after: List<Int>): AppState = copy(widgets = widgets - before.toSet() + before.zip(after).mapNotNull { (old, new) -> widgets[old]?.let { new to it } })
}

/** All that is known about the weather at a place. */
@Serializable
data class Report(
    val at: LatLon,
    val forecast: Forecast? = null,
    val air: Air? = null,
    val airAt: Long = 0,
    val alerts: List<Alert> = emptyList(),
    /** When the warnings were last asked for; 0 where nobody issues any we can read. */
    val alertsAt: Long = 0,
    /** Which model [forecast] came from. */
    val model: ForecastModel = ForecastModel.BEST,
)

/** The files: what was set up, or what a new installation starts with, and the last weather of each place. */
class Store(private val dir: File, private val new: AppState = AppState()) {
    private val state = File(dir, "state.json")
    private val weather = File(dir, "weather")

    fun load(): AppState = read(state, AppState.serializer()) ?: new
    fun save(value: AppState) = write(state, AppState.serializer(), value)

    fun reports(ids: Collection<String>): Map<String, Report> = ids.mapNotNull { id -> read(file(id), Report.serializer())?.let { id to it } }.toMap()
    fun save(id: String, report: Report) = write(file(id), Report.serializer(), report)
    fun delete(id: String) { file(id).delete() }

    private fun file(id: String) = File(weather, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' } + ".json")

    /** A file that cannot be read counts as none: starting fresh beats not starting. */
    fun <T> read(file: File, of: KSerializer<T>): T? = runCatching { StateJson.decodeFromString(of, file.readText()) }.getOrNull()

    /** Replaces the file in one step, so that a crash leaves the old one or the new one. */
    fun <T> write(file: File, of: KSerializer<T>, value: T) {
        file.parentFile?.mkdirs()
        val draft = File(file.path + ".new")
        draft.writeText(StateJson.encodeToString(of, value))
        Files.move(draft.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun <T> read(name: String, of: KSerializer<T>): T? = read(File(dir, name), of)
    fun <T> write(name: String, of: KSerializer<T>, value: T) = write(File(dir, name), of, value)
}
