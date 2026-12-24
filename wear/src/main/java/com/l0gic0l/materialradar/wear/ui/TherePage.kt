package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.radar.Telling
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.rememberNow
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.weather.AlertWords
import com.l0gic0l.materialradar.ui.weather.WeatherIcon

/** What is at the point of the map that was held: the echo there, the warnings, and the weather. */
@Composable
internal fun TherePage(app: AppModel, ways: Ways) {
    val model = app.radar
    val units = LocalUnits.current
    val now = rememberNow(app.clock)
    // It is forgotten once the map is back, which is while this page still leaves.
    var last by remember { mutableStateOf(model.tapped) }
    model.tapped?.let { last = it }
    val t = last
    val state by app.weather.state.collectAsStateWithLifecycle()
    val loop by model.engine.state.collectAsStateWithLifecycle()
    ListPage {
        title(t?.name?.name ?: "This point")
        if (t == null) return@ListPage
        val f = t.forecast
        item("now") {
            Row(shrinking().plain, Arrangement.Center, Alignment.CenterVertically) {
                val at = f?.nowAt(now)
                if (at != null) {
                    WeatherIcon(at.code, at.day, size = 36.dp)
                    Text(units.temp(at.temp), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.displaySmall)
                    Text(Condition.of(at.code).label(at.day), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                } else if (t.loading) CircularProgressIndicator(Modifier.size(28.dp))
                else Text("No forecast for this point", style = MaterialTheme.typography.bodyMedium)
            }
        }
        val reading = model.engine.read(t.at)?.let { Telling.of(it, units) }
        words(reading?.first ?: if (model.engine.covers(t.at)) "Nothing on the radar" else Telling.silence(loop))
        reading?.second?.takeIf { it.isNotEmpty() }?.let(::note)
        for (a in t.alerts.orEmpty()) button(a.event, AlertWords.span(a, now, f?.zoneId ?: app.zone, units), Icons.Rounded.Warning, "warning ${a.key}", colors = { warningColors(a) }) { ways.warning(t.name, a) }
        // The warnings drawn on the map are those of the weather service, in fewer words.
        for (m in t.marks.filter { m -> t.alerts.orEmpty().none(m::isAbout) }) { words(m.title); if (m.text.isNotEmpty()) note(m.text) }
        f?.let { Words.rainAhead(it, now, units) }?.let { note(it.title) }
        val name = t.name
        if (name != null) {
            val saved = state.pages.any { it.id == name.id }
            button(if (saved) "Open the weather" else "Add to places", icon = if (saved) Icons.Rounded.WbSunny else Icons.Rounded.BookmarkAdd, key = "add", colors = { ButtonDefaults.buttonColors() }) {
                if (saved) app.weather.select(name.id) else app.weather.addPlace(name)
                model.dismiss()
                ways.home()
            }
        }
        button("Back to the radar", icon = Icons.Rounded.Radar, onClick = ways::back)
        if (loop.slot?.ahead == true) note("The radar shows a forecast at the moment")
    }
}
