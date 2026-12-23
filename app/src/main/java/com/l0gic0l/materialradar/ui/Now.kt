package com.l0gic0l.materialradar.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.Instant
import kotlinx.coroutines.delay

/** What time it is, new every few seconds, for everything that says how long ago something was. */
@Composable
fun rememberNow(clock: () -> Instant): Instant {
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(clock) {
        while (true) {
            now = clock()
            delay(15_000)
        }
    }
    return now
}
