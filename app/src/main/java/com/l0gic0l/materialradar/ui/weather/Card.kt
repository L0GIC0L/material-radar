package com.l0gic0l.materialradar.ui.weather

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialradar.ui.motion.pressScale
import com.l0gic0l.materialradar.ui.theme.corner

/** A card of the weather page: what it is about, and that. */
@Composable
internal fun WeatherCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = corner(28.dp),
    tint: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    val inside: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = if (tint == Color.Unspecified) scheme.primary else tint)
                Text(title, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 8.dp).semantics { heading() })
                if (trailing != null) { Spacer(Modifier.weight(1f)); trailing() }
            }
            content()
        }
    }
    if (onClick == null) Surface(modifier.fillMaxWidth(), shape = shape, color = scheme.surfaceContainer, content = inside)
    else Surface(onClick, modifier.fillMaxWidth().pressScale(press, 0.98f), shape = shape, color = scheme.surfaceContainer, interactionSource = press, content = inside)
}
