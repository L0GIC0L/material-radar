@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import com.l0gic0l.materialradar.ui.expressive.rememberMorphingShape
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.weather.GlyphColors
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import kotlinx.coroutines.delay

/**
 * The app's mark: a shape that turns into another one every few seconds, carrying other weather each time.
 * A tap moves it on. It is only decoration, so TalkBack passes over it.
 */
@Composable
internal fun LivingMark(size: Dp, modifier: Modifier = Modifier, onTap: () -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    val moving = decorativeMotion()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(moving) {
        while (moving) {
            delay(3200)
            step++
        }
    }
    val shape = rememberMorphingShape(markShapes[step % markShapes.size], turn = 90f)
    val pop = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val ink = scheme.onPrimary
    Box(
        modifier
            .size(size)
            .clearAndSetSemantics {}
            .background(scheme.primary, shape)
            .clickable(interactionSource = null, indication = null) {
                step++
                onTap()
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(step, transitionSpec = { (scaleIn(pop, 0.2f) + fadeIn()) togetherWith (scaleOut(pop, 0.2f) + fadeOut()) }, label = "mark") { i ->
            val (code, day) = markWeather[i % markWeather.size]
            WeatherIcon(code, day, size = size * 0.56f, moving = true, named = false, colors = GlyphColors(ink, ink, ink, ink, ink, ink, ink, ink, line = true))
        }
    }
}

private val markShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided,
    MaterialShapes.Flower, MaterialShapes.SoftBurst, MaterialShapes.Cookie4Sided,
)

/** Sun, moon, sun behind a cloud, rain, snow, thunder and fog, as weather codes by day or by night. */
private val markWeather = listOf(0 to true, 2 to true, 63 to true, 95 to true, 0 to false, 73 to true, 45 to true)
