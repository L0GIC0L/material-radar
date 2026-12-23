package com.l0gic0l.materialradar.ui.weather

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.l0gic0l.materialradar.core.Sky

/** The colors of a sky from its [top] to the [horizon]. White text reads on the first three, which are behind it. */
@Immutable
data class SkyLook(
    val top: Color,
    val middle: Color,
    val low: Color,
    val horizon: Color,
    /** 0 by day, 1 at night. */
    val night: Float,
    /** 1 when the sun stands at the horizon. */
    val dusk: Float,
    /** How much of the sky is closed, from 0 to 1. */
    val cover: Float,
    /** How bright the stars are. */
    val stars: Float,
    val cloud: Color,
) {
    companion object {
        /** The sky under a sun that stands [altitude] degrees high, leaning a little towards the theme's color. */
        fun of(sky: Sky, strength: Int, altitude: Double, clouds: Int, lean: Color): SkyLook {
            val a = altitude.toFloat()
            val (high, down) = clearSky(a)
            val night = ((-a - 2f) / 10f).coerceIn(0f, 1f)
            val dusk = if (a > 0) (1 - a / 9f).coerceIn(0f, 1f) else (1 + a / 7f).coerceIn(0f, 1f)
            val gray = when (sky) {
                Sky.CLEAR -> 0f; Sky.MOSTLY_CLEAR -> 0.06f; Sky.PARTLY_CLOUDY -> 0.2f; Sky.CLOUDY -> 0.78f; Sky.SNOW -> 0.8f; Sky.DRIZZLE -> 0.82f
                Sky.FOG, Sky.RAIN, Sky.FREEZING_RAIN -> 0.88f; Sky.THUNDER -> 0.94f
            }
            // Heavy clouds are darker, and those of a thunderstorm violet.
            val heavy = when (sky) {
                Sky.THUNDER -> 0.5f; Sky.RAIN, Sky.FREEZING_RAIN -> 0.12f + 0.09f * strength; Sky.DRIZZLE -> 0.1f; Sky.CLOUDY -> 0.04f; else -> 0f
            }
            val upper = lerp(lerp(if (sky == Sky.THUNDER) Color(0xFF565A80) else Color(0xFF5E728C), Color(0xFF131A2B), night), Color(0xFF10131F), heavy)
            val lower = lerp(lerp(if (sky == Sky.SNOW || sky == Sky.FOG) Color(0xFFC3D0DE) else if (sky == Sky.THUNDER) Color(0xFF8785A8) else Color(0xFFA2B2C4), Color(0xFF2A3348), night), Color(0xFF1A1E2D), heavy)
            fun Color.lean(amount: Float) = lerp(this, lean, amount)
            val top = lerp(high, upper, gray).lean(0.12f)
            val horizon = lerp(down, lower, gray).lean(0.08f)
            val cover = maxOf(clouds / 100f, when (sky) { Sky.CLEAR, Sky.MOSTLY_CLEAR -> 0f; Sky.PARTLY_CLOUDY -> 0.35f; else -> 0.9f }).let { if (sky == Sky.CLEAR) it.coerceAtMost(0.1f) else if (sky == Sky.MOSTLY_CLEAR) it.coerceIn(0.12f, 0.3f) else if (sky == Sky.PARTLY_CLOUDY) it.coerceAtMost(0.7f) else it }
            val cloud = lerp(lerp(lerp(Color(0xFFF4F8FD), Color(0xFFFFC4A3), dusk * 0.55f), lower, gray * 0.6f), Color(0xFF39445F), night * 0.86f)
            // Between blue and orange lies rose, not the gray that mixing them gives.
            val rose = dusk * (1 - gray)
            return SkyLook(
                top.under(TEXT), lerp(lerp(top, horizon, 0.25f), Color(0xFF6A5AA6), rose * 0.55f).under(TEXT), lerp(lerp(top, horizon, 0.6f), Color(0xFFB45E86), rose * 0.7f).under(TEXT), horizon,
                night, dusk, cover, night * (1 - cover * 1.15f).coerceIn(0f, 1f).let { if (cover <= 0.1f) 1f else it }, cloud,
            )
        }

        /** The brightest ground on which white text has a contrast of 4.5. */
        private const val TEXT = 0.182f

        private fun Color.under(most: Float): Color {
            if (luminance() <= most) return this
            var low = 0f
            var high = 1f
            repeat(12) { ((low + high) / 2).let { m -> if (lerp(this, Color.Black, m).luminance() > most) low = m else high = m } }
            return lerp(this, Color.Black, high)
        }

        /** A sky without clouds by the altitude of the sun: high up, and down at the horizon. */
        private val SKIES = listOf(
            Triple(-18f, Color(0xFF070B22), Color(0xFF111A40)),
            Triple(-12f, Color(0xFF0C1438), Color(0xFF1D2A68)),
            Triple(-6f, Color(0xFF18285F), Color(0xFF5B4E96)),
            Triple(-4f, Color(0xFF233A7C), Color(0xFFB3607F)),
            Triple(-0.8f, Color(0xFF35559D), Color(0xFFFF9457)),
            Triple(3f, Color(0xFF3C74BE), Color(0xFFFFC987)),
            Triple(8f, Color(0xFF2B76CF), Color(0xFFA9D3F2)),
            Triple(25f, Color(0xFF1B66C9), Color(0xFF7DBDF2)),
        )

        fun clearSky(altitude: Float): Pair<Color, Color> {
            val i = SKIES.indexOfFirst { it.first >= altitude }
            if (i == 0) return SKIES[0].second to SKIES[0].third
            if (i < 0) return SKIES.last().second to SKIES.last().third
            val (a, b) = SKIES[i - 1] to SKIES[i]
            val t = (altitude - a.first) / (b.first - a.first)
            return lerp(a.second, b.second, t) to lerp(a.third, b.third, t)
        }
    }
}
