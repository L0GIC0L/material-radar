package com.l0gic0l.materialradar.wear.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.LIBRARIES
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.data.SOURCES
import com.l0gic0l.materialradar.data.Source
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits

/** Whether the watch gives away the colors of its face. */
@Composable
private fun rememberFace(): Boolean = LocalContext.current.let { remember(it) { faceColors(it) != null } }

private fun TransformingLazyColumnScope.choices(all: List<Choices>, prefs: UiPrefs, units: Units, face: Boolean, ways: Ways) {
    for (c in all) button(c.title, c.now(prefs, units, face), c.icon) { ways.choice(c) }
}

@Composable
internal fun SettingsPage(app: AppModel, ways: Ways) {
    val prefs = LocalPrefs.current
    val units = LocalUnits.current
    val face = rememberFace()
    ListPage {
        title("Settings")
        choices(Choices.UNITS, prefs, units, face, ways)
        title("Look")
        choices(Choices.LOOK, prefs, units, face, ways)
        title("Weather")
        switch("Start on the radar", null, prefs.startOnRadar, Icons.Rounded.Radar) { on -> app.prefs { copy(startOnRadar = on) } }
        choices(listOf(Choices.UPDATE, Choices.MODEL), prefs, units, face, ways)
        button("About", icon = Icons.Rounded.Info, onClick = ways::about)
    }
}

/** The answers to one question. */
@Composable
internal fun ChoicePage(app: AppModel, of: Choices?) {
    val prefs = LocalPrefs.current
    val answers = of?.answers(rememberFace()).orEmpty()
    // A long list opens where the present answer is.
    val at = remember { answers.indexOfFirst { it.given(prefs) }.let { if (it > 1) it + 1 else 0 } }
    ListPage(rememberTransformingLazyColumnState(at)) {
        title(of?.title ?: return@ListPage)
        for (a in answers) radio(a.label, a.about, a.given(prefs), a.sample) { app.prefs(a.give) }
        of.note?.let(::note)
    }
}

/** What is on the map, and how it looks. */
@Composable
internal fun LayersPage(app: AppModel, ways: Ways) {
    val prefs = LocalPrefs.current
    val units = LocalUnits.current
    val face = rememberFace()
    ListPage {
        title("Layers")
        choices(Choices.RADAR, prefs, units, face, ways)
        switch("Smooth motion", "Between the pictures", prefs.radar.glide, Icons.Rounded.SlowMotionVideo) { on -> app.radarPrefs { copy(glide = on) } }
        switch("Play by itself", "As soon as it has loaded", prefs.radar.autoPlay, Icons.Rounded.PlayCircle) { on -> app.radarPrefs { copy(autoPlay = on) } }
        title("On the map")
        for (o in OVERLAYS) switch(o.label, o.note, o in prefs.radar.overlays) { on -> app.radarPrefs { copy(overlays = if (on) overlays + o else overlays - o) } }
        note((listOf(BaseMap.credit(prefs.radar.map)) + app.radar.engine.state.value.credits).joinToString(", "))
    }
}

/** Looking through a single station takes more room for its buttons than a watch has. */
private val OVERLAYS = Overlay.entries - Overlay.SITES

/** What this is, and to whom it owes the weather and the maps. */
@Composable
internal fun AboutPage(app: AppModel) {
    val context = LocalContext.current
    val version = remember {
        @Suppress("DEPRECATION")
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    ListPage {
        title("Material Radar")
        words("Version $version")
        note("Free software without ads or tracking. The services below only learn the places whose weather they are asked for.")
        fun list(name: String, all: List<Source>) {
            title(name)
            for (s in all) { words(s.name); note(s.gives) }
        }
        list("Weather and maps", SOURCES)
        list("Built with", LIBRARIES)
        note("github.com/L0GIC0L/material-radar")
    }
}
