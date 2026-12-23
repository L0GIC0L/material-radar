package com.l0gic0l.materialradar.ui.weather

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.l0gic0l.materialradar.data.AirLevel
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalPrefs

/** The color of a temperature: blue when it is cold, gray when it is mild, orange to red when it is hot. */
internal object Heat {
    private val DARK = listOf(-20.0 to Color(0xFF4C7DFF), 4.0 to Color(0xFF7DB8FF), 12.5 to Color(0xFFD5DAE2), 20.0 to Color(0xFFFFC778), 28.0 to Color(0xFFFF9A4D), 38.0 to Color(0xFFFF6A47))
    private val LIGHT = listOf(-20.0 to Color(0xFF1F55D6), 4.0 to Color(0xFF3F8FE0), 12.5 to Color(0xFFA9B0B8), 20.0 to Color(0xFFDE9A3A), 28.0 to Color(0xFFD8641C), 38.0 to Color(0xFFBE2F1B))

    fun of(celsius: Double, dark: Boolean): Color {
        val table = if (dark) DARK else LIGHT
        val i = table.indexOfFirst { it.first >= celsius }
        if (i == 0) return table.first().second
        if (i < 0) return table.last().second
        val (a, b) = table[i - 1] to table[i]
        return lerp(a.second, b.second, ((celsius - a.first) / (b.first - a.first)).toFloat())
    }
}

/** How temperatures are colored: by [Heat], or in shades of the theme when the symbols are too. */
@Immutable
internal class HeatColors(private val dark: Boolean, private val theme: Color?) {
    fun of(celsius: Double, part: Float): Color = theme?.let { it.copy(alpha = 0.45f + 0.55f * part) } ?: Heat.of(celsius, dark)
}

@Composable
@ReadOnlyComposable
internal fun heatColors() = HeatColors(LocalDark.current, if (LocalPrefs.current.icons == IconStyle.COLORFUL) null else MaterialTheme.colorScheme.primary)

/** Colors that stand for good and bad. They always come with a word. */
internal enum class Grade(private val light: Long, private val dark: Long) {
    GOOD(0xFF1E8A4C, 0xFF6BD398), FAIR(0xFF8A7400, 0xFFE9CC52), HIGH(0xFFB85B00, 0xFFFFB169), BAD(0xFFC0341D, 0xFFFF8A73), WORSE(0xFF8140A8, 0xFFCDA2EE), WORST(0xFF7A1F3D, 0xFFE58BA9);

    fun color(dark: Boolean) = Color(if (dark) this.dark else light)

    companion object {
        fun of(level: AirLevel) = when (level) {
            AirLevel.GOOD -> GOOD; AirLevel.FAIR -> GOOD; AirLevel.MODERATE -> FAIR; AirLevel.SENSITIVE, AirLevel.POOR -> HIGH; AirLevel.UNHEALTHY -> BAD
            AirLevel.VERY_UNHEALTHY -> WORSE; AirLevel.HAZARDOUS -> WORST
        }
    }
}

/** The steps of the UV index, as the World Health Organization names them. */
internal enum class UvLevel(val label: String, val advice: String, val grade: Grade) {
    LOW("Low", "No protection needed", Grade.GOOD), MODERATE("Moderate", "Sunscreen if you are out for long", Grade.FAIR), HIGH("High", "Sunscreen, hat and shade at noon", Grade.HIGH),
    VERY_HIGH("Very high", "Avoid the sun around noon", Grade.BAD), EXTREME("Extreme", "Stay out of the sun around noon", Grade.WORSE);

    companion object {
        fun of(index: Double) = when { index < 2.5 -> LOW; index < 5.5 -> MODERATE; index < 7.5 -> HIGH; index < 10.5 -> VERY_HIGH; else -> EXTREME }
    }
}
