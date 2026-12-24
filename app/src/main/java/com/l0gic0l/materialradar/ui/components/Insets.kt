package com.l0gic0l.materialradar.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** App bar insets that also keep clear of display cutouts in landscape. */
val appBarInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)

/** What the phone draws along the bottom. A page scrolls on under the navigation bar and ends above it; a keypad stands above it. */
val bottomInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)

/** Whether a page reaches down to the edge of the screen, and not only to the app's own bar. */
val LocalReachesBottom = compositionLocalOf { true }

/** The height of the navigation bar, to add to the end of a list. */
val barRoom: Dp
    @Composable get() = if (LocalReachesBottom.current) bottomInsets.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding() else 0.dp

/** Keeps a page clear of a Scaffold's bars and of Android's keyboard, but lets it run on under the navigation bar. */
@Composable
fun Modifier.pagePadding(scaffold: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    val room = PaddingValues(start = scaffold.calculateStartPadding(direction), top = scaffold.calculateTopPadding(), end = scaffold.calculateEndPadding(direction))
    return padding(room).consumeWindowInsets(room).imePadding()
}
