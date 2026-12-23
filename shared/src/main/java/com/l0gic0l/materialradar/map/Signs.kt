package com.l0gic0l.materialradar.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.Flood
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SevereCold
import androidx.compose.material.icons.rounded.Storm
import androidx.compose.material.icons.rounded.Tornado
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.l0gic0l.materialradar.radar.Marks
import com.l0gic0l.materialradar.radar.Sign

/** Draws the small pictures on the map. */
object Signs {
    private val GLYPHS: Map<Sign, ImageVector> by lazy {
        mapOf(
            Sign.TORNADO to Icons.Rounded.Tornado, Sign.ROTATION to Icons.Rounded.Storm, Sign.HAIL to Icons.Rounded.Grain, Sign.WIND to Icons.Rounded.Air, Sign.SNOW to Icons.Rounded.AcUnit, Sign.ICE to Icons.Rounded.SevereCold,
            Sign.RAIN to Icons.Rounded.WaterDrop, Sign.FLOOD to Icons.Rounded.Flood, Sign.LIGHTNING to Icons.Rounded.Bolt, Sign.FIRE to Icons.Rounded.LocalFireDepartment, Sign.OTHER to Icons.Rounded.PriorityHigh,
            Sign.HURRICANE to Icons.Rounded.Cyclone, Sign.TROPICAL to Icons.Rounded.Cyclone, Sign.RADAR to Icons.Rounded.Radar,
        )
    }

    private const val EDGE = 0xCC000000.toInt()
    private const val COLD = 0xFF448AFF.toInt()
    private const val WARM = 0xFFFF5252.toInt()

    /** [density] pixels a dp. */
    fun picture(sign: Sign, color: Int, density: Float): Bitmap {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = EDGE; style = Paint.Style.STROKE; strokeWidth = 1.5f }
        fun draw(width: Float, height: Float, paint: Canvas.() -> Unit) =
            Bitmap.createBitmap(Math.round(width * density), Math.round(height * density), Bitmap.Config.ARGB_8888).also { Canvas(it).apply { scale(density, density) }.paint() }
        return when (sign) {
            Sign.STORM -> draw(12f, 12f) {
                drawCircle(6f, 6f, 4f, Paint(edge).apply { strokeWidth = 4f })
                drawCircle(6f, 6f, 4f, Paint(edge).apply { this.color = color; strokeWidth = 2f })
            }
            Sign.PILL -> draw(34f, 20f) { RectF(1f, 1f, 33f, 19f).let { drawRoundRect(it, 9f, 9f, fill); drawRoundRect(it, 9f, 9f, edge) } }
            // The line of the front runs through the middle; the pips stand on the side it is moving to.
            Sign.COLD -> draw(16f, 20f) { drawPath(triangle(8f), fill) }
            Sign.WARM -> draw(16f, 20f) { drawPath(bump(8f, up = true), fill) }
            Sign.OCCLUDED -> draw(32f, 20f) { drawPath(triangle(8f), fill); drawPath(bump(24f, up = true), fill) }
            Sign.STATIONARY -> draw(32f, 20f) { drawPath(triangle(8f), Paint(fill).apply { this.color = COLD }); drawPath(bump(24f, up = false), Paint(fill).apply { this.color = WARM }) }
            else -> {
                val large = sign == Sign.HURRICANE || sign == Sign.TROPICAL
                val r = if (large) 15f else 11f
                draw(r * 2 + 2, r * 2 + 2) {
                    drawCircle(r + 1, r + 1, r, fill)
                    drawCircle(r + 1, r + 1, r, edge)
                    val size = r * 1.42f
                    val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = if (Marks.light(color)) 0xFF14181C.toInt() else 0xFFFFFFFF.toInt() }
                    val fit = Matrix().apply { setScale(size / 24, size / 24); postTranslate(r + 1 - size / 2, r + 1 - size / 2) }
                    for (p in paths(GLYPHS.getValue(sign).root)) drawPath(Path(p).apply { transform(fit) }, glyph)
                }
            }
        }
    }

    private fun triangle(x: Float) = Path().apply { moveTo(x - 6.5f, 10.5f); lineTo(x + 6.5f, 10.5f); lineTo(x, 0.5f); close() }
    private fun bump(x: Float, up: Boolean) = Path().apply { arcTo(RectF(x - 6.5f, 3.5f, x + 6.5f, 16.5f), if (up) 180f else 0f, 180f); close() }

    private fun paths(group: VectorGroup): List<Path> = group.flatMap { node -> when (node) { is VectorPath -> listOf(node.pathData.toPath().asAndroidPath()); is VectorGroup -> paths(node) } }
}
