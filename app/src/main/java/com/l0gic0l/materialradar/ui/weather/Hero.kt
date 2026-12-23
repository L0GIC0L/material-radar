@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.Sky
import com.l0gic0l.materialradar.core.SunMoon
import com.l0gic0l.materialradar.data.Forecast
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Status
import com.l0gic0l.materialradar.data.Words
import com.l0gic0l.materialradar.ui.expressive.RollingText
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Lifts white letters off a bright cloud without looking like a shadow. */
private val LIFT = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 1.5f), 9f)

/** A forecast this old, in seconds, is not to be mistaken for the present. */
private const val OLD = 2 * 3600

/** The sky over a place, with the weather there in large letters. [room] is what the status bar takes at the top. */
@Composable
internal fun Hero(
    place: Place,
    f: Forecast?,
    status: Status,
    now: Instant,
    high: Dp,
    modifier: Modifier = Modifier,
    room: Dp = 0.dp,
    open: Boolean = true,
    active: Boolean = true,
    pages: Int = 1,
    page: Int = 0,
    slide: () -> Float = { 0f },
    gone: () -> Float = { 0f },
) {
    val zone = f?.zoneId ?: runCatching { ZoneId.of(place.zone) }.getOrDefault(ZoneId.systemDefault())
    val minute = now.epochSecond / 60
    val at = remember(f, minute) { f?.nowAt(now) }
    val sky = remember(at, place.at, minute) {
        if (at != null) SkyState.of(at, place.at, zone, now)
        else SunMoon.sunPosition(now, place.at.lat, place.at.lon).let { SkyState(Condition(Sky.MOSTLY_CLEAR), 20, it.altitude, 0.5f, 0.5f, false, 3f) }
    }
    val units = LocalUnits.current
    val type = MaterialTheme.typography
    val low = high < 300.dp
    Box(modifier.testTag("hero").semantics(mergeDescendants = true) {}) {
        SkyScene(sky, Modifier.matchParentSize().graphicsLayer { translationY = gone() * 0.35f }, active, open, slide)
        Column(
            Modifier.fillMaxWidth().heightIn(min = high).graphicsLayer { translationY = gone() * 0.2f; alpha = (1 - gone() / (size.height * 0.62f)).coerceIn(0f, 1f) }
                .padding(start = 24.dp, end = 24.dp, top = room + if (low) 10.dp else 16.dp, bottom = minOf(high * 0.21f, LAND) + 6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (place.isHere) Icon(Icons.Rounded.NearMe, "Your location", Modifier.padding(end = 6.dp).size(18.dp), tint = Color.White)
                        Text(place.name, style = type.titleLarge.lifted(), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    }
                    if (!low && place.region.isNotEmpty()) Text(place.region, style = type.bodyMedium.lifted(), color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (pages > 1) Dots(pages, page, Modifier.padding(start = 12.dp))
            }
            Spacer(Modifier.weight(1f))
            if (f == null || at == null) {
                if (status.loading || status.problem == null) LoadingIndicator(Modifier.size(56.dp), color = Color.White)
                Text(status.problem?.label ?: "Loading the forecast", style = type.titleMedium.lifted(), color = Color.White, modifier = Modifier.padding(top = 8.dp))
                return@Column
            }
            val c = Condition.of(at.code)
            RollingText(
                units.temp(at.temp),
                style = type.displayLarge.lifted().copy(fontSize = if (low) 76.sp else 108.sp, lineHeight = if (low) 68.sp else 96.sp, letterSpacing = (-0.04).em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None), platformStyle = PlatformTextStyle(includeFontPadding = false), fontWeight = FontWeight(LocalPrefs.current.numbers.weight)), color = Color.White,
            )
            Text(c.label(at.day), style = (if (low) type.titleLarge else type.headlineSmall).lifted(), fontWeight = FontWeight.Bold, color = Color.White)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Feels like ${units.temp(at.feels)}", style = type.bodyLarge.lifted(), color = Color.White)
                f.daysFrom(now, 1).firstOrNull()?.let { d ->
                    Bound(Icons.Rounded.ArrowUpward, "High", units.temp(maxOf(d.high, at.temp)))
                    Bound(Icons.Rounded.ArrowDownward, "Low", units.temp(minOf(d.low, at.temp)))
                }
            }
            val trouble = status.problem != null || now.epochSecond - f.fetchedAt > OLD
            if (trouble) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CloudOff, null, Modifier.size(16.dp), tint = Color.White)
                Text(listOfNotNull(status.problem?.label?.substringBefore(','), Words.age(Instant.ofEpochSecond(f.fetchedAt), now).replaceFirstChar { if (status.problem != null) it.lowercase() else it.toString() }).joinToString(", "), style = type.bodyMedium.lifted(), color = Color.White, modifier = Modifier.padding(start = 6.dp))
            } else if (!low) remember(f, minute / 30, units) { Words.versusYesterday(f, now, units) }?.let { Text(it, style = type.bodyMedium.lifted(), color = Color.White.copy(alpha = 0.92f), modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}

private fun TextStyle.lifted() = copy(shadow = LIFT)

@Composable
private fun Bound(icon: ImageVector, name: String, value: String) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "$name $value" }, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
        Text(value, style = MaterialTheme.typography.bodyLarge.lifted(), fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 2.dp))
    }
}

/** Which of the places this is: a dot for each, the open one stretched. */
@Composable
private fun Dots(count: Int, open: Int, modifier: Modifier) {
    val says = Modifier.semantics { contentDescription = "Place ${open + 1} of $count" }
    if (count > 9) {
        Text("${open + 1} / $count", style = MaterialTheme.typography.labelLarge.lifted(), color = Color.White, modifier = modifier.then(says).clearAndSetSemantics { contentDescription = "Place ${open + 1} of $count" })
        return
    }
    Canvas(modifier.then(says).size((count * 11 + 10).dp, 7.dp)) {
        val r = size.height / 2
        var x = 0f
        for (i in 0 until count) {
            val wide = if (i == open) 17.dp.toPx() else size.height
            drawRoundRect(Color.White.copy(alpha = if (i == open) 1f else 0.5f), Offset(x, 0f), Size(wide, size.height), CornerRadius(r))
            x += wide + 4.dp.toPx()
        }
    }
}

/** How far a page is from the middle of the screen, in pages. */
internal fun away(page: Int, current: Int, fraction: Float): Float = (current - page + fraction).let { if (abs(it) < 0.001f) 0f else it.coerceIn(-1f, 1f) }
