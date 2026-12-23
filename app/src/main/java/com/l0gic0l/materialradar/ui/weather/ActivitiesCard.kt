package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocalCarWash
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.OutdoorGrill
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Yard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Activities
import com.l0gic0l.materialradar.data.Activity
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Outlook
import com.l0gic0l.materialradar.ui.expressive.Badge
import com.l0gic0l.materialradar.ui.expressive.ShapeBadge
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.tint
import java.time.Instant

private val Activity.icon: ImageVector
    get() = when (this) {
        Activity.RUNNING -> Icons.AutoMirrored.Rounded.DirectionsRun; Activity.CYCLING -> Icons.AutoMirrored.Rounded.DirectionsBike; Activity.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk; Activity.GARDEN -> Icons.Rounded.Yard
        Activity.PICNIC -> Icons.Rounded.OutdoorGrill; Activity.LAUNDRY -> Icons.Rounded.LocalLaundryService; Activity.CAR_WASH -> Icons.Rounded.LocalCarWash; Activity.STARGAZING -> Icons.Rounded.AutoAwesome
    }

/** "Best from 1 PM to 3 PM", and what gets in the way if something does. */
internal fun Outlook.words(f: Forecast, units: Units): String = "${units.hour(f.at(from))} to ${units.hour(f.at(to))}" + (reason?.let { ", ${it.replaceFirstChar(Char::lowercase)}" } ?: "")

private fun verdict(score: Int) = when { score >= 85 -> "Great" to Grade.GOOD; score >= 72 -> "Good" to Grade.GOOD; score >= 45 -> "Fair" to Grade.FAIR; else -> "Poor" to Grade.BAD }

/** What the day is good for, each with its best hours. */
@Composable
internal fun ActivitiesCard(f: Forecast, now: Instant, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDark.current
    val all = remember(f, now.epochSecond / 1800) { Activities.today(f, now).sortedByDescending { it.score } }
    if (all.isEmpty()) return
    val night = all.all { it.activity == Activity.STARGAZING }
    WeatherCard(if (night) "Good for tonight" else "Good for today", Icons.Rounded.TaskAlt, modifier, tint = tint(180f).strong) {
        Column(Modifier.padding(top = 6.dp)) {
            all.forEachIndexed { i, o ->
                val (word, grade) = verdict(o.score)
                val c = tint(i * 42f)
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    ShapeBadge(o.activity.icon, Badge.entries[i % Badge.entries.size], c.container, c.onContainer, size = 38.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                        Text(o.activity.label, style = MaterialTheme.typography.titleSmall)
                        Text(o.words(f, units), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    Column(Modifier.width(64.dp), horizontalAlignment = Alignment.End) {
                        Text(word, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = grade.color(dark), textAlign = TextAlign.End)
                        val part = swinging(o.score / 100f)
                        Canvas(Modifier.padding(top = 4.dp).fillMaxWidth().height(5.dp)) {
                            val r = CornerRadius(size.height / 2)
                            drawRoundRect(scheme.surfaceContainerHighest, cornerRadius = r)
                            drawRoundRect(grade.color(dark), Offset.Zero, Size((size.width * part).coerceAtLeast(size.height), size.height), r)
                        }
                    }
                }
            }
        }
    }
}
