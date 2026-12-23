package com.l0gic0l.materialradar.ui.radar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CrisisAlert
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Flood
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.SsidChart
import androidx.compose.material.icons.rounded.Storm
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Tornado
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.graphics.vector.ImageVector
import com.l0gic0l.materialradar.data.Overlay
import com.l0gic0l.materialradar.radar.Sign

internal val Overlay.symbol: ImageVector
    get() = when (this) {
        Overlay.WARNINGS -> Icons.Rounded.Warning
        Overlay.ALERTS -> Icons.Rounded.Campaign
        Overlay.CELLS -> Icons.Rounded.Storm
        Overlay.LIGHTNING -> Icons.Rounded.Bolt
        Overlay.WIND -> Icons.Rounded.Air
        Overlay.STATIONS -> Icons.Rounded.Thermostat
        Overlay.REPORTS -> Icons.Rounded.Flag
        Overlay.OUTLOOK -> Icons.Rounded.Assessment
        Overlay.FRONTS -> Icons.Rounded.SsidChart
        Overlay.TROPICAL -> Icons.Rounded.Cyclone
        Overlay.QUAKES -> Icons.Rounded.CrisisAlert
        Overlay.FIRES -> Icons.Rounded.LocalFireDepartment
        Overlay.AVIATION -> Icons.Rounded.Flight
        Overlay.SITES -> Icons.Rounded.SettingsInputAntenna
        Overlay.NIGHT -> Icons.Rounded.DarkMode
    }

/** The picture beside the text of a mark that was touched. */
internal val Sign?.symbol: ImageVector
    get() = when (this) {
        Sign.TORNADO, Sign.ROTATION -> Icons.Rounded.Tornado
        Sign.HAIL, Sign.ICE -> Icons.Rounded.Grain
        Sign.STORM -> Icons.Rounded.Thunderstorm
        Sign.WIND -> Icons.Rounded.Air
        Sign.SNOW -> Icons.Rounded.AcUnit
        Sign.RAIN -> Icons.Rounded.Umbrella
        Sign.FLOOD -> Icons.Rounded.Flood
        Sign.LIGHTNING -> Icons.Rounded.Bolt
        Sign.FIRE -> Icons.Rounded.LocalFireDepartment
        Sign.HURRICANE, Sign.TROPICAL -> Icons.Rounded.Cyclone
        Sign.RADAR -> Icons.Rounded.SettingsInputAntenna
        Sign.COLD, Sign.WARM, Sign.OCCLUDED, Sign.STATIONARY -> Icons.Rounded.SsidChart
        else -> Icons.Rounded.Info
    }
