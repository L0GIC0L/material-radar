package com.l0gic0l.materialradar.wear.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScreenScaffoldDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/** Between the edge of a surface and what is written on it. */
internal val PAD = 14.dp

/** Between what belongs together. */
internal val GAP = 4.dp

/** A page that is a list: the crown scrolls it, and what is in it shrinks towards the edges. It begins [top] below the upper edge. [end] hugs the lower edge when the list has ended. */
@Composable
internal fun ListPage(state: TransformingLazyColumnState = rememberTransformingLazyColumnState(), top: Dp? = null, end: (@Composable BoxScope.() -> Unit)? = null, content: TransformingLazyColumnScope.() -> Unit) {
    val usual = ScreenScaffoldDefaults.contentPadding
    val side = usual.calculateLeftPadding(LayoutDirection.Ltr)
    val room = PaddingValues(side, top ?: usual.calculateTopPadding(), side, usual.calculateBottomPadding())
    val list: @Composable BoxScope.(PaddingValues) -> Unit = { TransformingLazyColumn(Modifier.fillMaxSize(), state, it, content = content) }
    if (end == null) ScreenScaffold(state, contentPadding = room, content = list) else ScreenScaffold(state, end, contentPadding = room, content = list)
}

/** What lets a part of a list shrink towards the edges: [box] for its frame, [surface] for a button or card in it. */
internal class Shrinking(private val scope: TransformingLazyColumnItemScope, private val spec: TransformationSpec) {
    val surface = with(scope) { SurfaceTransformation(spec) }
    val box: Modifier get() = Modifier.fillMaxWidth().transformedHeight(scope, spec)

    /** For what is neither a button nor a card. */
    val plain: Modifier get() = box.graphicsLayer { with(surface) { applyContainerTransformation(); applyContentTransformation() } }
}

@Composable
internal fun TransformingLazyColumnItemScope.shrinking(): Shrinking {
    val spec = rememberTransformationSpec()
    return remember(this, spec) { Shrinking(this, spec) }
}

internal fun TransformingLazyColumnScope.title(text: String) = item { shrinking().let { s -> ListHeader(s.box.semantics { heading() }, transformation = s.surface) { Text(text, maxLines = 2, textAlign = TextAlign.Center) } } }

/** A few words between the buttons. */
internal fun TransformingLazyColumnScope.note(text: String) = item {
    Text(text, shrinking().plain.padding(horizontal = PAD, vertical = GAP), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
}

internal fun TransformingLazyColumnScope.button(
    label: String, about: String? = null, icon: ImageVector? = null, key: Any? = label, colors: (@Composable () -> ButtonColors)? = null, enabled: Boolean = true, onLong: Pair<String, () -> Unit>? = null, onClick: () -> Unit,
) = item(key) {
    val s = shrinking()
    FilledTonalButton(
        onClick, s.box, onLongClick = onLong?.second, onLongClickLabel = onLong?.first, enabled = enabled, colors = colors?.invoke() ?: ButtonDefaults.filledTonalButtonColors(), transformation = s.surface,
        icon = icon?.let { { Icon(it, null, Modifier.size(ButtonDefaults.IconSize)) } },
        secondaryLabel = about?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
    ) { Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis) }
}

internal fun TransformingLazyColumnScope.switch(label: String, about: String?, on: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) = item(label) {
    val s = shrinking()
    SwitchButton(
        on, onChange, s.box, transformation = s.surface, icon = icon?.let { { Icon(it, null, Modifier.size(ButtonDefaults.IconSize)) } },
        secondaryLabel = about?.let { { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis) } },
    ) { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

internal fun TransformingLazyColumnScope.radio(label: String, about: String? = null, on: Boolean, sample: (@Composable () -> Unit)? = null, onSelect: () -> Unit) = item(label) {
    val s = shrinking()
    RadioButton(on, onSelect, s.box, transformation = s.surface, icon = sample?.let { { it() } }, secondaryLabel = about?.let { { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis) } }) { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** A line that rather gets smaller than ends in dots: half a name or a number without its unit is worth little. */
@Composable
internal fun Fitting(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = LocalContentColor.current) =
    BasicText(text, modifier, style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(8.sp, style.fontSize, 0.5.sp))
