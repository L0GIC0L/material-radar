package com.l0gic0l.materialradar.ui.expressive

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.ui.theme.corner

/**
 * One choice out of many: a row that shows what is chosen and opens a menu of all [options]. A few
 * short ones are better served by a [ConnectedChoice].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChoiceMenu(
    label: String,
    options: List<String>,
    selected: Int,
    shape: Shape,
    modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val turn by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "arrow")
    val slide = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    Box(modifier.fillMaxWidth()) {
        Surface(shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clip(shape).clickable(role = Role.DropdownList) { open = true }) {
            Row(Modifier.heightIn(min = 72.dp).padding(start = if (leading == null) 20.dp else 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                leading?.invoke()
                Column(Modifier.weight(1f).padding(start = if (leading == null) 0.dp else 14.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                    AnimatedContent(
                        selected,
                        transitionSpec = {
                            val up = if (targetState > initialState) 1 else -1
                            (slideInVertically(slide) { up * it / 2 } + fadeIn(fade)) togetherWith
                                (slideOutVertically(slide) { -up * it / 2 } + fadeOut(fade)) using SizeTransform(clip = false)
                        },
                        label = "choice",
                    ) { Text(options[it.coerceIn(0, options.lastIndex)], style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                }
                Surface(shape = rememberMorphingShape(if (open) MaterialShapes.Cookie9Sided else MaterialShapes.Circle), color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer, modifier = Modifier.padding(start = 12.dp).size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.rotate(turn)) }
                }
            }
        }
        val scroll = rememberScrollState()
        val itemHeight = with(LocalDensity.current) { 48.dp.roundToPx() }
        // The menu opens at the option chosen now, with a couple before it in sight.
        LaunchedEffect(open) { if (open) scroll.scrollTo(((selected - 2) * itemHeight).coerceAtLeast(0)) }
        DropdownMenu(open, { open = false }, modifier = Modifier.widthIn(min = 220.dp).padding(horizontal = 4.dp), scrollState = scroll, shape = corner(20.dp), containerColor = scheme.surfaceContainerLow) {
            options.forEachIndexed { i, option ->
                SelectableDropdownMenuItem(
                    selected = i == selected,
                    onClick = {
                        open = false
                        if (i != selected) onSelect(i)
                    },
                    text = { Text(option) },
                    shapes = MenuDefaults.itemShape(i, options.size),
                    selectedLeadingIcon = { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp)) },
                )
            }
        }
    }
}
