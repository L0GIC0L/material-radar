@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialradar.RadarApp
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.Reach
import com.l0gic0l.materialradar.data.StateJson
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.ui.components.PageColumn
import com.l0gic0l.materialradar.ui.components.PageScaffold
import com.l0gic0l.materialradar.ui.expressive.SectionTitle
import com.l0gic0l.materialradar.ui.expressive.Stack
import com.l0gic0l.materialradar.ui.motion.AnimationSpeed
import com.l0gic0l.materialradar.ui.settings.ChoiceRow
import com.l0gic0l.materialradar.ui.settings.RowFrame
import com.l0gic0l.materialradar.ui.settings.SwitchRow
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.ui.theme.corner
import com.l0gic0l.materialradar.work.Schedule
import java.time.Instant

/** Which place a widget shows, and how. Android opens it from the menu of a widget; before Android 12 also when one is added. */
class WidgetSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val number = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val answer = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, number)
        // Leaving without a word means that the widget is not wanted after all.
        setResult(RESULT_CANCELED, answer)
        val kind = AppWidgetManager.getInstance(this)?.getAppWidgetInfo(number)?.provider?.className
        if (kind == null) { finish(); return }
        val radar = kind == RadarWidgetReceiver::class.java.name
        enableEdgeToEdge()
        AnimationSpeed.refresh(this)
        val weather = RadarApp.of(this).weather
        setContent {
            val state by weather.state.collectAsStateWithLifecycle()
            RadarTheme(state.prefs) {
                WidgetSetupScreen(radar, state, state.widgets[number] ?: WidgetSetup(), { WidgetPreview(radar, state, it) }, onBack = ::finish) { setup ->
                    weather.update { copy(widgets = widgets + (number to setup)) }
                    Schedule.now(this)
                    setResult(RESULT_OK, answer)
                    finish()
                }
            }
        }
    }
}

private val KeepSetup = Saver<WidgetSetup, String>({ StateJson.encodeToString(WidgetSetup.serializer(), it) }, { StateJson.decodeFromString(WidgetSetup.serializer(), it) })

@Composable
internal fun WidgetSetupScreen(radar: Boolean, state: AppState, start: WidgetSetup, preview: @Composable (WidgetSetup) -> Unit, onBack: () -> Unit, onDone: (WidgetSetup) -> Unit) {
    var setup by rememberSaveable(stateSaver = KeepSetup) { mutableStateOf(start) }
    val ground = MaterialTheme.colorScheme.surfaceContainer
    PageScaffold(
        if (radar) "Radar widget" else "Forecast widget", onBack,
        floating = { ExtendedFloatingActionButton({ onDone(setup) }) { Icon(Icons.Default.Check, null); Text("Done", Modifier.padding(start = 10.dp)) } },
    ) { m ->
        PageColumn(m) {
            preview(setup)
            Column {
                SectionTitle("Look", Modifier.padding(bottom = 8.dp))
                if (radar) Stack(listOf(0, 1)) { row, shape ->
                    Surface(Modifier.fillMaxWidth(), shape, ground) {
                        if (row == 0) ChoiceRow("Area", "How much of the land around it", Icons.Rounded.ZoomOutMap, Reach.entries.map { it.label }, setup.reach.ordinal) { setup = setup.copy(reach = Reach.entries[it]) }
                        else SwitchRow("Play the last hour", "Moves only while the home screen is in view", Icons.Rounded.PlayCircle, setup.loop) { setup = setup.copy(loop = it) }
                    }
                } else Surface(Modifier.fillMaxWidth(), corner(24.dp), ground) {
                    ChoiceRow("Background", "The sky as it is there, or a color of the theme", Icons.Rounded.Wallpaper, listOf("Sky", "Plain"), if (setup.plain) 1 else 0) { setup = setup.copy(plain = it == 1) }
                }
            }
            Column(Modifier.selectableGroup()) {
                SectionTitle("Place", Modifier.padding(bottom = 8.dp))
                val chosen = setup.place?.takeIf { id -> state.pages.any { it.id == id } }
                Stack(listOf(null) + state.pages) { place, shape ->
                    Surface(Modifier.fillMaxWidth(), shape, ground) {
                        val on = place?.id == chosen
                        val (title, more, icon) = if (place == null) Triple("First in the list", state.pages.firstOrNull()?.let { "Now ${it.name}" } ?: "There is none yet; add one in the app", Icons.Rounded.Star)
                        else Triple(place.name, if (place.isHere) "Follows the phone" else place.region.ifEmpty { null }, if (place.isHere) Icons.Rounded.MyLocation else Icons.Rounded.Place)
                        PlaceRow(title, more, icon, on) { setup = setup.copy(place = place?.id) }
                    }
                }
            }
            // So that the last row can be moved out from under the button.
            Box(Modifier.size(56.dp))
        }
    }
}

@Composable
private fun PlaceRow(title: String, more: String?, icon: ImageVector, on: Boolean, onPick: () -> Unit) =
    RowFrame(title, more, icon, Modifier.selectable(on, role = Role.RadioButton, onClick = onPick), active = on) { if (on) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }

/** Shows what is inside, but lets nobody touch it. */
private class Behind(context: Context) : FrameLayout(context) {
    init { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    override fun onInterceptTouchEvent(e: MotionEvent) = true
}

/** The widget as it will be, made by the same code. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@Composable
private fun WidgetPreview(radar: Boolean, state: AppState, setup: WidgetSetup) {
    val context = LocalContext.current
    val app = RadarApp.of(context)
    val scheme = MaterialTheme.colorScheme
    val units = LocalUnits.current
    val density = LocalDensity.current.density
    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer)), corner(28.dp)).padding(16.dp).semantics { contentDescription = "Preview" }, Alignment.Center) {
        BoxWithConstraints {
            val size = DpSize(minOf(maxWidth, 380.dp), if (radar) 200.dp else 230.dp)
            val reports by app.weather.reports.collectAsStateWithLifecycle()
            val views by produceState<RemoteViews?>(null, setup, state, reports, size) {
                val place = state.placeOf(setup)
                val facts = Facts(place, place?.let { reports[it.id] }, state.prefs, units, setup, Instant.now())
                suspend fun draw(strip: Strip?) { value = GlanceRemoteViews().compose(context, size) { if (radar) RadarWidgetContent(facts, strip) else WeatherWidgetContent(facts) }.remoteViews }
                if (!radar) { draw(null); return@produceState }
                if (value == null) draw(null)
                sceneOf(context, state, setup, size.width.value.toInt(), size.height.value.toInt())?.let {
                    app.radars.make(PREVIEW, it, density, Widgets.limit(context))
                    draw(app.radars.read(PREVIEW))
                }
            }
            AndroidView(::Behind, Modifier.size(size)) { frame -> views?.let { frame.removeAllViews(); frame.addView(it.apply(frame.context, frame)) } }
        }
    }
}

/** No widget gets this number. */
private const val PREVIEW = 0
