@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.materialradar.ui.settings

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialradar.core.Condition
import com.l0gic0l.materialradar.core.whole
import com.l0gic0l.materialradar.data.IconShape
import com.l0gic0l.materialradar.data.LookPreset
import com.l0gic0l.materialradar.data.RadarPrefs
import com.l0gic0l.materialradar.data.ScreenTransition
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.radar.Frame
import com.l0gic0l.materialradar.radar.Glide
import com.l0gic0l.materialradar.radar.Kind
import com.l0gic0l.materialradar.radar.Legend
import com.l0gic0l.materialradar.radar.MapWindow
import com.l0gic0l.materialradar.radar.Motion
import com.l0gic0l.materialradar.radar.Painter
import com.l0gic0l.materialradar.radar.RadarPalette
import com.l0gic0l.materialradar.radar.Scale
import com.l0gic0l.materialradar.radar.Scales
import com.l0gic0l.materialradar.ui.effects.PageBackdrop
import com.l0gic0l.materialradar.ui.effects.rememberParticleState
import com.l0gic0l.materialradar.ui.expressive.Badge
import com.l0gic0l.materialradar.ui.expressive.Fitting
import com.l0gic0l.materialradar.ui.expressive.RollingText
import com.l0gic0l.materialradar.ui.expressive.ShapeBadge
import com.l0gic0l.materialradar.ui.expressive.fitted
import com.l0gic0l.materialradar.ui.motion.decorativeMotion
import com.l0gic0l.materialradar.ui.motion.rememberSeconds
import com.l0gic0l.materialradar.ui.motion.reveal
import com.l0gic0l.materialradar.ui.radar.LegendRow
import com.l0gic0l.materialradar.ui.radar.mapColors
import com.l0gic0l.materialradar.ui.radar.miniature
import com.l0gic0l.materialradar.ui.radar.radarTones
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import com.l0gic0l.materialradar.ui.theme.corner
import com.l0gic0l.materialradar.ui.theme.schemeOf
import com.l0gic0l.materialradar.ui.theme.tint
import com.l0gic0l.materialradar.ui.weather.SkyScene
import com.l0gic0l.materialradar.ui.weather.SkyState
import com.l0gic0l.materialradar.ui.weather.WeatherIcon
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * The card on top of a Settings page: a small working model of what the page changes. TalkBack skips
 * those that only show how something looks.
 */

@Composable
private fun PreviewCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerHigh, content: @Composable () -> Unit) {
    Surface(shape = corner(28.dp), color = color, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier.fillMaxWidth()) { content() }
}

/** An afternoon with a few clouds. */
private val afternoon = SkyState(Condition.of(2), 45, 24.0, 0.72f, 0.4f, false, 4f)

/** A sky with its large number, over badges and symbols: colors, corners, shapes and numbers at a glance. */
@Composable
internal fun LookPreview() {
    val prefs = LocalPrefs.current
    val particles = rememberParticleState()
    PreviewCard(Modifier.clearAndSetSemantics {}, MaterialTheme.colorScheme.background) {
        Row(Modifier.height(168.dp)) {
            Box(Modifier.weight(0.46f)) {
                SkyScene(afternoon, Modifier.fillMaxSize(), open = false)
                Text(LocalUnits.current.temp(21.5), color = Color.White, fontSize = 60.sp, lineHeight = 64.sp, fontWeight = FontWeight(prefs.numbers.weight), maxLines = 1, modifier = Modifier.padding(start = 14.dp, top = 10.dp))
            }
            Box(Modifier.weight(0.54f).clipToBounds()) {
                PageBackdrop(prefs.backdrop, particles, Modifier.fillMaxSize())
                Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in listOf(listOf(Icons.Rounded.Air to -100f, Icons.Rounded.WaterDrop to -25f), listOf(Icons.Rounded.Compress to 60f, Icons.Rounded.WbTwilight to 130f))) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((icon, turn) in row) {
                                val c = tint(turn)
                                Box(Modifier.weight(1f).fillMaxSize().clip(corner(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                                    ShapeBadge(icon, if (turn < 0) Badge.COOKIE else Badge.CLOVER, c.container, c.onContainer, size = 34.dp)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().clip(corner(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (code in listOf(0, 3, 61, 95)) WeatherIcon(code, true, size = 28.dp)
                    }
                }
            }
        }
    }
}

/** The looks that change several settings at once, each as a small picture of itself. */
@Composable
internal fun LookPresetRow(prefs: UiPrefs, onPick: (LookPreset) -> Unit) {
    val systemDark = isSystemInDarkTheme()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (preset in LookPreset.entries) {
            val look = remember(preset, prefs) { preset.applyTo(prefs) }
            val scheme = remember(preset, systemDark) { schemeOf(preset.applyTo(UiPrefs()), systemDark) }
            PresetCard(preset, look, if (preset == LookPreset.WALLPAPER && prefs.dynamicColor) MaterialTheme.colorScheme else scheme, chosen = look == prefs) { onPick(preset) }
        }
    }
}

@Composable
private fun PresetCard(preset: LookPreset, look: UiPrefs, scheme: ColorScheme, chosen: Boolean, onClick: () -> Unit) {
    val corners = look.corners.factor
    val border by animateColorAsState(if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "preset")
    val shapes = when (look.iconShape) {
        IconShape.MIXED -> listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny)
        IconShape.COOKIE -> List(3) { MaterialShapes.Cookie9Sided }
        IconShape.CIRCLE -> List(3) { MaterialShapes.Circle }
        IconShape.SQUARE -> List(3) { MaterialShapes.Square }
    }
    Column(
        Modifier
            .width(112.dp)
            .clip(RoundedCornerShape(20.dp * corners))
            .background(scheme.background)
            .border(if (chosen) 3.dp else 1.dp, border, RoundedCornerShape(20.dp * corners))
            .selectable(chosen, role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shapes.zip(listOf(scheme.primary, scheme.tertiary, scheme.secondary)).forEach { (shape, color) -> Box(Modifier.size(22.dp).background(color, shape.toShape())) }
        }
        Box(Modifier.fillMaxWidth().height(16.dp).background(scheme.primaryContainer, RoundedCornerShape(8.dp * corners)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.padding(end = 4.dp).size(16.dp))
            Fitting(preset.label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        }
    }
}

/** Plays the screen change, a spring and a new number. It plays again after every change, and on a tap. */
@Composable
internal fun MotionPreview(prefs: UiPrefs) {
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(prefs.motion, prefs.motionSpeed, prefs.transition, prefs.arrival, prefs.reduceMotion) { round++ }
    PreviewCard {
        Box(Modifier.clickable(onClickLabel = "Play again") { round++ }) {
            Row(Modifier.height(190.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ScreenModel(prefs.transition, round)
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    SpringModel(round)
                    NumberModel(prefs, round)
                }
            }
            IconButton(onClick = { round++ }, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Rounded.Replay, contentDescription = "Play again") }
        }
    }
}

/** A small phone on which a screen opens over the forecast. */
@Composable
private fun ScreenModel(kind: ScreenTransition, round: Int) {
    val scheme = MaterialTheme.colorScheme
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val open = remember { Animatable(1f) }
    LaunchedEffect(round) {
        open.snapTo(0f)
        delay(350)
        open.animateTo(1f, spec)
    }
    Box(Modifier.width(86.dp).fillMaxSize().clearAndSetSemantics {}.clip(corner(16.dp)).background(scheme.surfaceContainerLowest)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0..3) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0..1) Box(Modifier.weight(1f).height(28.dp).background(if (row == 1 && i == 0) scheme.primary else scheme.primaryContainer, corner(8.dp)))
            }
        }
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                val p = open.value
                when (kind) {
                    ScreenTransition.GROW -> {
                        scaleX = 0.2f + 0.8f * p
                        scaleY = scaleX
                        alpha = (p * 3f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.28f, 0.34f)
                    }
                    ScreenTransition.SLIDE -> translationX = (1f - p) * size.width
                    ScreenTransition.RISE -> translationY = (1f - p) * size.height
                    ScreenTransition.FADE -> alpha = p.coerceIn(0f, 1f)
                }
            }.background(scheme.primary, corner(16.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.width(36.dp).height(8.dp).background(scheme.onPrimary, corner(4.dp)))
            for (i in 0..2) Box(Modifier.fillMaxWidth().height(20.dp).background(scheme.onPrimary.copy(alpha = 0.25f), corner(6.dp)))
        }
    }
}

/** A badge that jumps from one end of a track to the other. */
@Composable
private fun SpringModel(round: Int) {
    val scheme = MaterialTheme.colorScheme
    val at by animateFloatAsState(if (round % 2 == 0) 0f else 1f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "spring")
    BoxWithConstraints(Modifier.padding(end = 40.dp).fillMaxWidth().height(48.dp).clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
        val run = maxWidth - 44.dp
        Box(Modifier.fillMaxWidth().height(6.dp).background(scheme.primaryContainer, corner(3.dp)))
        ShapeBadge(Icons.Rounded.WbSunny, Badge.COOKIE, scheme.primary, scheme.onPrimary, Modifier.graphicsLayer { translationX = run.toPx() * at; rotationZ = at * 180f }, size = 44.dp)
    }
}

/** A temperature that comes in. */
@Composable
private fun NumberModel(prefs: UiPrefs, round: Int) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(92.dp).clearAndSetSemantics {}.clip(corner(20.dp)).background(scheme.surfaceContainerLowest)) {
        WeatherIcon(2, true, Modifier.align(Alignment.TopStart).padding(12.dp), 32.dp, moving = true, named = false)
        Text(
            LocalUnits.current.temp(if (round % 2 == 0) 21.5 else 23.0),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight(prefs.numbers.weight),
            modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 16.dp, vertical = 6.dp).reveal(prefs.arrival, replay = round),
        )
    }
}

/** What a storm looks like in the chosen colors on the chosen map, painted the way the radar paints it. */
@Composable
internal fun RadarPreview(prefs: RadarPrefs) {
    val tones = radarTones()
    val units = LocalUnits.current
    val map = mapColors(prefs.map)
    val shades = remember(prefs.colors, tones, prefs.hideWeak) { Painter.shades(RadarPalette.of(prefs.colors, Scale.TYPED, tones, prefs.hideWeak), Scale.TYPED) }
    val sheets = remember(prefs.hideWeak, prefs.smooth) { SampleStorm.frames.map { Painter.sheet(it, it.window, prefs.smooth, prefs.hideWeak) } }
    val out = remember { IntArray(SampleStorm.WIDTH * SampleStorm.HEIGHT) }
    val seconds = rememberSeconds(decorativeMotion())
    PreviewCard(Modifier.clearAndSetSemantics {}) {
        Column {
            Canvas(Modifier.fillMaxWidth().height(158.dp).clipToBounds()) {
                miniature(prefs.map, map)
                val at = (seconds.floatValue * prefs.speed.pace + SampleStorm.BEST) % sheets.size
                val i = at.toInt()
                if (prefs.glide && i < sheets.lastIndex) Glide(sheets[i], sheets[i + 1], SampleStorm.motions[i], at - i).paint(shades, out) else Painter.paint(sheets[i], shades, out)
                drawImage(Bitmap.createBitmap(out, SampleStorm.WIDTH, SampleStorm.HEIGHT, Bitmap.Config.ARGB_8888).asImageBitmap(), dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = prefs.opacity / 100f, filterQuality = if (prefs.smooth) FilterQuality.Low else FilterQuality.None)
            }
            if (prefs.legend) LegendRow(remember(prefs.colors, tones, units) { Legend.of(Scale.TYPED, prefs.colors, tones, units) }, Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

/** A made-up line of storms with snow behind it, on its way from left to right. */
private object SampleStorm {
    const val WIDTH = 112
    const val HEIGHT = 46
    const val COUNT = 28

    /** The one to show when nothing moves. */
    const val BEST = 11

    val frames: List<Frame> by lazy {
        val window = MapWindow(8, 0, 0, WIDTH, HEIGHT)
        List(COUNT) { i ->
            val t = i / (COUNT - 1f)
            Frame(ByteArray(WIDTH * HEIGHT) { p ->
                val x = (p % WIDTH) / WIDTH.toFloat()
                val y = (p / WIDTH) / HEIGHT.toFloat()
                val dbz = dbz(x, y, t)
                if (dbz < 4) 0 else Scales.typed(if (x + 0.5f * y < 0.05f + 0.75f * t - 0.12f) Kind.SNOW else Kind.RAIN, dbz.toDouble())
            }, window, Scale.TYPED)
        }
    }

    val motions by lazy { frames.zipWithNext { a, b -> Motion.between(a, b) } }

    private fun dbz(x: Float, y: Float, t: Float): Float {
        // Where the front of the line is at this height.
        val front = 0.1f + 0.95f * t - 0.16f * y + 0.03f * sin(9 * y + 2 * t)
        val behind = front - x
        fun bell(v: Float) = exp(-v * v)
        val cores = 0.72f + 0.28f * sin(17 * y + 4 * t) * sin(7 * y - 3 * t)
        val rain = if (behind > 0) 36 * bell((behind - 0.16f) / 0.15f) * (0.8f + 0.2f * sin(21 * x + 9 * y)) else 0f
        return maxOf(63 * bell(behind / 0.045f) * cores, rain)
    }
}

/** One of everything in the chosen units. */
@Composable
internal fun UnitsPreview() {
    val u = LocalUnits.current
    val samples = listOf(
        "Temperature" to "${whole(u.temp.of(21.5))} ${u.temp.label}", "Wind" to u.speed(6.7), "Rain" to u.rain(8.4),
        "Pressure" to u.pressure(1016.0), "Visibility" to u.distance(16_093.0), "Sunset" to clockWords(18 * 60 + 45, u),
    )
    PreviewCard {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in samples.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((name, value) in row) Column(Modifier.weight(1f).clip(corner(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Fitting(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BoxWithConstraints { RollingText(value, style = fitted(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), constraints.maxWidth, value)) }
                }
            }
        }
    }
}

/** The app's mark, for the About page. */
@Composable
internal fun AboutPreview() {
    PreviewCard {
        Column(Modifier.fillMaxWidth().heightIn(min = 170.dp).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            LivingMark(96.dp)
            Text("Material Radar", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        }
    }
}
