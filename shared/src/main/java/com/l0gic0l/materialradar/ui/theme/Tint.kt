package com.l0gic0l.materialradar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/** A strong color and a pale one, each with the color that reads on it. */
@Immutable
data class Tint(val strong: Color, val onStrong: Color, val container: Color, val onContainer: Color)

/** The theme's main colors, turned [turn] degrees round the color wheel unless card colors are switched off. */
@Composable
fun tint(turn: Float): Tint {
    val s = MaterialTheme.colorScheme
    val t = if (LocalPrefs.current.cardColors) turn else 0f
    return remember(t, s.primary, s.onPrimary, s.primaryContainer, s.onPrimaryContainer) {
        Tint(s.primary.tuned(t), s.onPrimary.tuned(t), s.primaryContainer.tuned(t), s.onPrimaryContainer.tuned(t))
    }
}
