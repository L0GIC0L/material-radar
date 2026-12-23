package com.l0gic0l.materialradar.ui.expressive

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/** A line that rather gets smaller than loses letters: a number without its last digit is worse than none. */
@Composable
internal fun Fitting(text: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) =
    Text(text, modifier, color, autoSize = TextAutoSize.StepBased(8.sp, style.fontSize, 0.25.sp), style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

@Composable
internal fun Fitting(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified) = Fitting(AnnotatedString(text), modifier, style, color)

/** The [style], smaller if one of [texts] would not fit into [room], as far as it can still be read. With the longest there are among them, the size stays while the words change. */
@Composable
internal fun fitted(style: TextStyle, room: Int, vararg texts: String): TextStyle {
    val ruler = rememberTextMeasurer()
    // Digits that roll are rounded up to whole pixels one by one, so each letter may need one more.
    val part = texts.minOf { (room - it.length).toFloat() / ruler.measure(it, style, softWrap = false, maxLines = 1).size.width.coerceAtLeast(1) }
    // By way of pixels, as large letters grow less than small ones when Android makes them larger.
    return if (part >= 1) style else style.copy(fontSize = with(LocalDensity.current) { (style.fontSize.toPx() * 0.97f * part).coerceAtLeast(8.sp.toPx()).toSp() })
}
