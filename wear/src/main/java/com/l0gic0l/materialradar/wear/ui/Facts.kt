package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Masks
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.core.compass
import com.l0gic0l.materialradar.data.Day
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.tint
import com.l0gic0l.materialradar.ui.weather.Feel
import com.l0gic0l.materialradar.ui.weather.Trend
import com.l0gic0l.materialradar.ui.weather.UvLevel
import java.time.Instant
import kotlin.math.roundToInt

/** A number that has a name, and what it means. [turn] sets the color of its symbol apart, in degrees round the color wheel. */
internal class Fact(val name: String, val value: String, val about: String?, val icon: ImageVector, val turn: Float)

/** What is known about the weather now, beyond the temperature. */
internal fun factsNow(f: Forecast, report: Report, place: Place, now: Instant, units: Units): List<Fact> {
    val n = f.nowAt(now)
    val today = f.daysFrom(now, 1).firstOrNull()
    return listOfNotNull(
        Fact("Wind", units.speed(n.wind), "${compass(n.windFrom.toDouble())}${n.gust?.let { ", gusts ${units.speed.of(it).roundToInt()}" }.orEmpty()}", Icons.Rounded.Air, 0f),
        Fact("Humidity", "${n.humidity}%", "Dew point ${units.temp(n.dew)}", Icons.Rounded.Opacity, -30f),
        n.uv?.let { Fact("UV index", "${it.roundToInt()}", UvLevel.of(it).label, Icons.Rounded.WbSunny, 40f) },
        report.air?.index(place.country)?.let { Fact("Air quality", "${it.number}", it.level.label, Icons.Rounded.Masks, 100f) },
        Fact("Pressure", units.pressure(n.pressure), Trend.of(f, now)?.label, Icons.Rounded.Compress, 70f),
        n.visibility?.let { Fact("Visibility", units.distance(it), Feel.sight(it), Icons.Rounded.Visibility, 130f) },
    ) + sun(f, today, units)
}

internal fun factsOf(f: Forecast, d: Day, units: Units): List<Fact> = listOfNotNull(
    Fact(if (d.snow * 1.43 > d.rain * 0.5 && d.snow >= 0.1) "Snow" else "Rain", d.chance?.let { "$it%" } ?: "–", if (d.snow * 1.43 > d.rain * 0.5 && d.snow >= 0.1) units.snow(d.snow) else if (d.rain >= 0.1) units.rain(d.rain) else "Dry", Icons.Rounded.Umbrella, -30f),
    Fact("Wind", units.speed(d.wind), "${compass(d.windFrom.toDouble())}${d.gust?.let { ", gusts ${units.speed.of(it).roundToInt()}" }.orEmpty()}", Icons.Rounded.Air, 0f),
) + sun(f, d, units) + listOfNotNull(d.uv?.let { Fact("UV index", "${it.roundToInt()}", UvLevel.of(it).label, Icons.Rounded.WbSunny, 40f) })

private fun sun(f: Forecast, d: Day?, units: Units): List<Fact> = if (d == null || d.sunrise == 0L || d.sunset == 0L) emptyList() else listOf(
    Fact("Sunrise", units.time(f.at(d.sunrise)), null, Icons.Rounded.WbTwilight, 20f),
    Fact("Sunset", units.time(f.at(d.sunset)), null, Icons.Rounded.WbTwilight, -60f),
)

/** The facts in pairs, side by side. */
internal fun TransformingLazyColumnScope.facts(all: List<Fact>) {
    for (pair in all.chunked(2)) item(pair.first().name) {
        Row(shrinking().plain.height(IntrinsicSize.Min), Arrangement.spacedBy(GAP)) { for (f in pair) Tile(f, Modifier.weight(1f).fillMaxHeight()) }
    }
}

@Composable
private fun Tile(f: Fact, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(modifier.background(scheme.surfaceContainer, RoundedCornerShape(18.dp)).semantics(mergeDescendants = true) {}.padding(horizontal = 10.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(f.icon, null, Modifier.size(16.dp), tint = tint(f.turn).strong)
        Text(f.name, style = type.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
        Text(f.value, style = type.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (f.about != null) Text(f.about, style = type.bodyExtraSmall, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** The lowest and the highest temperature, and between them where they stand among those of the other days. */
@Composable
internal fun Range(low: Double, high: Double, from: Double, to: Double, modifier: Modifier = Modifier) {
    val units = LocalUnits.current
    val style = MaterialTheme.typography.labelMedium
    val scheme = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(units.temp(low), style = style, color = scheme.onSurfaceVariant, maxLines = 1)
        RangeBar(low, high, from, to, Modifier.weight(1f).padding(horizontal = 6.dp))
        Text(units.temp(high), style = style, color = scheme.onSurface, maxLines = 1)
    }
}
