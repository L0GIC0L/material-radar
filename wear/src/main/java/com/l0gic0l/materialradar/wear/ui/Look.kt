package com.l0gic0l.materialradar.wear.ui

import android.content.Context
import androidx.compose.material3.ColorScheme as PhoneColors
import androidx.compose.material3.MaterialTheme as PhoneTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.dynamicColorScheme
import com.l0gic0l.materialradar.data.MotionStyle
import com.l0gic0l.materialradar.data.ThemeMode
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.RadarTheme
import com.l0gic0l.materialradar.ui.theme.schemeOf

/** On a watch everything is on black, whatever the settings say about light and dark. */
internal fun UiPrefs.onWatch() = copy(theme = ThemeMode.DARK, pureBlack = true)

/** The colors of the watch face, in the roles the phone's Material has for them. Only Wear OS 6 and later have any to give. */
internal fun faceColors(context: Context): PhoneColors? = dynamicColorScheme(context)?.run {
    darkColorScheme(
        primary = primaryDim, onPrimary = onPrimary, primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
        secondary = secondaryDim, onSecondary = onSecondary, secondaryContainer = secondaryContainer, onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiaryDim, onTertiary = onTertiary, tertiaryContainer = tertiaryContainer, onTertiaryContainer = onTertiaryContainer,
        background = Color.Black, surface = Color.Black, onBackground = onBackground, onSurface = onSurface, onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLow = surfaceContainerLow, surfaceContainer = surfaceContainer, surfaceContainerHigh = surfaceContainerHigh, outline = outline, outlineVariant = outlineVariant,
        error = error, onError = onError, errorContainer = errorContainer, onErrorContainer = onErrorContainer,
    )
}

/** The palette of the phone in the roles that Wear's Material has for it. */
internal fun PhoneColors.forWatch() = ColorScheme(
    primary = primary, primaryDim = lerp(primary, primaryContainer, 0.3f), primaryContainer = primaryContainer, onPrimary = onPrimary, onPrimaryContainer = onPrimaryContainer,
    secondary = secondary, secondaryDim = lerp(secondary, secondaryContainer, 0.3f), secondaryContainer = secondaryContainer, onSecondary = onSecondary, onSecondaryContainer = onSecondaryContainer,
    tertiary = tertiary, tertiaryDim = lerp(tertiary, tertiaryContainer, 0.3f), tertiaryContainer = tertiaryContainer, onTertiary = onTertiary, onTertiaryContainer = onTertiaryContainer,
    surfaceContainerLow = surfaceContainerLow, surfaceContainer = surfaceContainer, surfaceContainerHigh = surfaceContainerHigh, onSurface = onSurface, onSurfaceVariant = onSurfaceVariant,
    outline = outline, outlineVariant = outlineVariant, background = Color.Black, onBackground = onBackground,
    error = error, errorDim = lerp(error, errorContainer, 0.3f), errorContainer = errorContainer, onError = onError, onErrorContainer = onErrorContainer,
)

/** The colors [prefs] give, for what is drawn outside of the app: tiles and complications. */
internal fun colorsOf(context: Context, prefs: UiPrefs): PhoneColors = prefs.onWatch().let { p -> schemeOf(p, systemDark = true, wallpaper = if (p.dynamicColor) faceColors(context) else null) }

/** The theme of the phone app, for all that both apps draw alike, and within it Wear's own in the same colors. */
@Composable
fun WatchTheme(prefs: UiPrefs, content: @Composable () -> Unit) {
    val still = LocalReduceMotion.current
    RadarTheme(prefs.onWatch().let { if (still) it.copy(reduceMotion = true) else it }, wallpaper = { context, _ -> faceColors(context) }) {
        MaterialTheme(
            colorScheme = PhoneTheme.colorScheme.forWatch(),
            motionScheme = if (prefs.motion == MotionStyle.BOUNCY) MotionScheme.expressive() else MotionScheme.standard(),
            content = content,
        )
    }
}
