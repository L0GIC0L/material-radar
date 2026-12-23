package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.Masks
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.data.Air
import com.l0gic0l.materialradar.data.AirLevel
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.tint
import kotlin.math.roundToInt

/** Countries that use the European index. */
private val EUROPE = setOf("AT", "BE", "BG", "CH", "CY", "CZ", "DE", "DK", "EE", "ES", "FI", "FR", "GB", "GR", "HR", "HU", "IE", "IS", "IT", "LI", "LT", "LU", "LV", "MT", "NL", "NO", "PL", "PT", "RO", "SE", "SI", "SK")

/** The air quality on the scale people know where the place is, with what to make of it. */
@Composable
internal fun AirCard(air: Air, country: String, modifier: Modifier = Modifier) {
    val european = country in EUROPE && air.eu != null
    val index = (if (european) air.eu else air.us) ?: return
    val level = if (european) AirLevel.eu(index) else AirLevel.us(index)
    val grade = Grade.of(level)
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    WeatherCard("Air quality", Icons.Rounded.Masks, modifier, tint = tint(120f).strong) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                Text("$index", style = type.headlineMedium, fontWeight = FontWeight.Bold)
                Text(level.label, style = type.titleMedium, fontWeight = FontWeight.Bold, color = grade.color(LocalDark.current), modifier = Modifier.padding(start = 10.dp, bottom = 3.dp))
                Spacer(Modifier.weight(1f))
                Text(if (european) "European index" else "US index", style = type.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
            }
            Text(level.advice, style = type.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
        }
        if (european) Scale(listOf(Grade.GOOD to 20f, Grade.GOOD to 20f, Grade.FAIR to 20f, Grade.HIGH to 20f, Grade.WORSE to 20f, Grade.WORST to 20f), index / 120f)
        else Scale(listOf(Grade.GOOD to 50f, Grade.FAIR to 50f, Grade.HIGH to 50f, Grade.BAD to 50f, Grade.WORSE to 100f, Grade.WORST to 100f), index / 400f)
        val parts = listOfNotNull(air.pm25?.let { "PM2.5" to it }, air.pm10?.let { "PM10" to it }, air.ozone?.let { "Ozone" to it }, air.no2?.let { "NO₂" to it }, air.so2?.let { "SO₂" to it }, air.co?.let { "CO" to it })
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in parts.chunked(3)) Row(Modifier.fillMaxWidth()) {
                for ((name, value) in row) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(name, style = type.labelMedium, color = scheme.onSurfaceVariant)
                    Text(if (value < 10) "%.1f".format(java.util.Locale.US, value) else "${value.roundToInt()}", style = type.titleSmall)
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Text("Amounts in µg/m³", style = type.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** What is in bloom, where a model knows. */
@Composable
internal fun PollenCard(air: Air, modifier: Modifier = Modifier) {
    val all = air.pollen.sortedByDescending { it.grains }
    if (all.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    WeatherCard("Pollen", Icons.Rounded.Grass, modifier, tint = tint(150f).strong) {
        if (all.first().grains < 1) Text("Nothing in bloom", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
        else Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in all.filter { it.grains >= 1 }) Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text(p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    p.level, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = when (p.level) { "Low" -> Grade.GOOD.color(dark); "Moderate" -> Grade.FAIR.color(dark); "High" -> Grade.HIGH.color(dark); "Very high" -> Grade.BAD.color(dark); else -> scheme.onSurfaceVariant },
                )
            }
        }
    }
}
