package com.l0gic0l.materialradar.ui.radar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.map.MapColors
import com.l0gic0l.materialradar.radar.Tones
import com.l0gic0l.materialradar.ui.theme.LocalDark
import com.l0gic0l.materialradar.ui.theme.LocalScheme

/** The colors the radar's own Theme palette is made of. */
@Composable
fun radarTones(): Tones = LocalScheme.current.let { s -> Tones(s.primary.toArgb(), s.tertiary.toArgb(), s.error.toArgb(), LocalDark.current) }

/** The colors of the map in that [style], which may be the theme's own. */
@Composable
fun mapColors(style: MapStyle): MapColors {
    val s = LocalScheme.current
    val dark = LocalDark.current
    return remember(style, s, dark) { MapColors.of(style, dark, s.surface.toArgb(), s.onSurface.toArgb(), s.primary.toArgb()) }
}
