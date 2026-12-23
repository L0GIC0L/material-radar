package com.l0gic0l.materialradar.ui.weather

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Severity
import com.l0gic0l.materialradar.ui.expressive.Stack
import com.l0gic0l.materialradar.ui.motion.rememberTick
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object AlertWords {
    private val DAY = DateTimeFormatter.ofPattern("EEE ", Locale.US)

    /** "Until 9:00 PM", or both ends if it has not begun; with the day where it is not today. */
    fun span(a: Alert, now: Instant, zone: ZoneId, units: Units): String {
        fun say(t: Long) = Instant.ofEpochSecond(t).atZone(zone).let { (if (it.toLocalDate() == now.atZone(zone).toLocalDate()) "" else DAY.format(it)) + units.time(it) }
        return if (a.from <= now.epochSecond) "Until ${say(a.until)}" else "From ${say(a.from)} to ${say(a.until)}"
    }

    /** The bulletin without the line breaks that were made for a teleprinter; its paragraphs and lists stay. */
    fun flow(text: String): String = text.trim().split(Regex("\\n\\s*\\n")).joinToString("\n\n") { it.trim().replace(Regex("\\n(?!\\s*[-*•])\\s*"), " ") }
}

/** As many as are shown before one has to ask for the rest. */
private const val FEW = 3

/** The warnings for a place, the worst first. */
@Composable
internal fun AlertCards(alerts: List<Alert>, now: Instant, zone: ZoneId, modifier: Modifier = Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    val few = alerts.size > FEW + 1 && !all
    Column(modifier) {
        Stack(if (few) alerts.take(FEW) else alerts) { a, shape -> AlertCard(a, now, zone, shape) }
        if (few) TextButton({ all = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("${alerts.size - FEW} more warnings") }
    }
}

/** A warning: what and until when, and everything else about it on a tap. */
@Composable
internal fun AlertCard(a: Alert, now: Instant, zone: ZoneId, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val units = LocalUnits.current
    val tick = rememberTick()
    var open by rememberSaveable(a.id) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "turn")
    val (ground, ink) = when (a.severity) {
        Severity.EXTREME -> scheme.error to scheme.onError
        Severity.SEVERE -> scheme.errorContainer to scheme.onErrorContainer
        Severity.MODERATE -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.surfaceContainerHigh to scheme.onSurface
    }
    Surface({ tick(); open = !open }, Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Open" else "Closed" }, shape = shape, color = ground, contentColor = ink) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (a.severity <= Severity.MODERATE) Icons.Rounded.Warning else Icons.Rounded.Info, null, Modifier.size(26.dp))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(a.event, style = type.titleMedium, fontWeight = FontWeight.Bold)
                    Text(AlertWords.span(a, now, zone, units), style = type.bodyMedium)
                }
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(22.dp).rotate(turn))
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (a.instruction.isNotBlank()) Text(AlertWords.flow(a.instruction), style = type.bodyMedium, fontWeight = FontWeight.Bold)
                    if (a.text.isNotBlank()) Text(AlertWords.flow(a.text), style = type.bodyMedium)
                    if (a.area.isNotBlank()) Text("For ${a.area}", style = type.bodySmall)
                    if (a.sender.isNotBlank()) Text("From ${a.sender}", style = type.bodySmall)
                }
            }
        }
    }
}
