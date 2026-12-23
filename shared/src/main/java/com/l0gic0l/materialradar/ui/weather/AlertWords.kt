package com.l0gic0l.materialradar.ui.weather

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.data.Alert
import com.l0gic0l.materialradar.data.Severity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object AlertWords {
    private val DAY = DateTimeFormatter.ofPattern("EEE ", Locale.US)

    /** "Until 9:00 PM", or both ends if it has not begun; with the day where it is not today. */
    fun span(a: Alert, now: Instant, zone: ZoneId, units: Units): String {
        fun say(t: Long) = Instant.ofEpochSecond(t).atZone(zone).let { (if (it.toLocalDate() == now.atZone(zone).toLocalDate()) "" else DAY.format(it)) + units.time(it) }
        return if (a.from <= now.epochSecond) "Until ${say(a.until)}" else "From ${say(a.from)} to ${say(a.until)}"
    }
}

/** What a warning is written on, and in which color. */
fun ColorScheme.of(severity: Severity): Pair<Color, Color> = when (severity) {
    Severity.EXTREME -> error to onError
    Severity.SEVERE -> errorContainer to onErrorContainer
    Severity.MODERATE -> tertiaryContainer to onTertiaryContainer
    else -> surfaceContainerHigh to onSurface
}
