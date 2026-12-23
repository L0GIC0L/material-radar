package com.l0gic0l.materialradar.ui.adaptive

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Fold state that matters for layout; [hinge] is in window pixels. */
data class Fold(val tabletop: Boolean = false, val book: Boolean = false, val hinge: Rect? = null)

/**
 * How the window is shared out:
 * PHONE – one thing at a time, with the destinations along the bottom;
 * RAIL – one thing at a time, with the destinations at the side and cards in two columns;
 * PAIR – a page beside the radar;
 * BOOK – the same on either side of a vertical fold;
 * TABLETOP – what is looked at above a horizontal fold, what is touched below it.
 */
enum class Room { PHONE, RAIL, PAIR, BOOK, TABLETOP }

fun roomFor(width: Dp, height: Dp, fold: Fold): Room = when {
    fold.tabletop -> Room.TABLETOP
    fold.book -> Room.BOOK
    width >= 840.dp && height >= 480.dp -> Room.PAIR
    // A phone held sideways has no height to give away to a bar along the bottom.
    width >= 600.dp -> Room.RAIL
    else -> Room.PHONE
}

/** The window's fold, read once for the whole app so a newly opened screen sees it on its first frame. */
val LocalFold = compositionLocalOf<Fold?> { null }

/** How the window is shared out at the moment. */
val LocalRoom = compositionLocalOf { Room.PHONE }

/**
 * False while the screen is sliding or scaling in a navigation transition. Positions measured
 * then are not where the screen will settle, so [HingeSplit] ignores them.
 */
val LocalScreenSettled = compositionLocalOf { true }

@Composable
fun currentFold(): Fold = LocalFold.current ?: rememberFold()

@Composable
fun rememberFold(): Fold {
    val posture = currentWindowAdaptiveInfo().windowPosture
    val folded = posture.hingeList.firstOrNull { !it.isFlat || it.isSeparating }
    return remember(posture) {
        when {
            folded == null -> Fold()
            posture.isTabletop || !folded.isVertical -> Fold(tabletop = true, hinge = folded.bounds)
            else -> Fold(book = true, hinge = folded.bounds)
        }
    }
}

/**
 * Lays out [first] and [second] on either side of the fold ([vertical] fold: left/right,
 * otherwise top/bottom). Without hinge bounds the space is split in half.
 */
@Composable
fun HingeSplit(
    vertical: Boolean,
    hinge: Rect?,
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    val settled = LocalScreenSettled.current
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { if (settled) origin = it.positionInWindow() }) {
        val density = LocalDensity.current
        val totalPx = if (vertical) constraints.maxWidth else constraints.maxHeight
        val (startPx, endPx) = splitAt(hinge, origin, vertical, totalPx)
        val start = with(density) { startPx.toDp() }
        val gap = with(density) { (endPx - startPx).toDp() }
        if (vertical) {
            Row(Modifier.fillMaxSize()) {
                first(Modifier.width(start).fillMaxHeight())
                Spacer(Modifier.width(gap))
                second(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                first(Modifier.height(start).fillMaxWidth())
                Spacer(Modifier.height(gap))
                second(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** Where the [hinge] begins and ends within something [total] pixels long that starts at [origin]; the middle without one. */
fun splitAt(hinge: Rect?, origin: Offset?, vertical: Boolean, total: Int): Pair<Int, Int> {
    val middle = total / 2 to total / 2
    if (hinge == null || origin == null) return middle
    val a = (if (vertical) hinge.left - origin.x else hinge.top - origin.y).toInt()
    val b = (if (vertical) hinge.right - origin.x else hinge.bottom - origin.y).toInt()
    // Hinge data that would leave one side unusably small is ignored.
    return if (a > total / 4 && a < total * 3 / 4 && b >= a) a to b.coerceAtMost(total) else middle
}
