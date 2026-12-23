package com.l0gic0l.materialradar.ui

import androidx.compose.runtime.Stable
import com.l0gic0l.materialradar.data.Locator
import com.l0gic0l.materialradar.data.Weather
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.work.Gadgets
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The model with what only a phone has. */
@Stable
class PhoneModel(
    web: Web,
    weather: Weather,
    locator: Locator,
    /** Who takes the weather for a watch or band. */
    val gadgets: Gadgets,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    compute: CoroutineDispatcher = Dispatchers.Default,
    clock: () -> Instant = Instant::now,
    zone: ZoneId = ZoneId.systemDefault(),
) : AppModel(web, weather, locator, scope, compute, clock, zone)
