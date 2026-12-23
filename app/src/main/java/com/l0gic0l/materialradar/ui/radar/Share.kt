package com.l0gic0l.materialradar.ui.radar

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.FileProvider
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.map.BaseMap
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.ui.theme.LocalPrefs
import com.l0gic0l.materialradar.ui.theme.LocalScheme
import com.l0gic0l.materialradar.ui.theme.LocalUnits
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hands the picture on the map to whatever app is picked, with its time and its sources below it: of a map that is wider
 * than what can be seen of it, the pixels in the middle. Null while there is no map to take it from.
 */
@Composable
internal fun rememberShare(app: AppModel): ((seen: Int?) -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val units = LocalUnits.current
    val style = LocalPrefs.current.radar.map
    val scheme = LocalScheme.current
    val take = app.radar.map.picture ?: return null
    return remember(take, density, units, style, scheme) {
        { seen ->
            scope.launch {
                val state = app.radar.engine.state.value
                val map = take()?.let { if (seen == null || seen >= it.width) it else Bitmap.createBitmap(it, (it.width - seen) / 2, 0, seen, it.height) }
                if (map == null) { app.say("There is no picture yet"); return@launch }
                val time = state.slot?.time
                val near = app.weather.state.value.pages.minByOrNull { it.at.distanceTo(app.radar.map.eye.center) }?.takeIf { it.at.distanceTo(app.radar.map.eye.center) < 200_000 }
                val credits = listOf(BaseMap.credit(style)) + state.credits
                val picture = withContext(Dispatchers.Default) {
                    Postcard.make(map, listOfNotNull("Radar", near?.name).joinToString(", "), time?.let { Postcard.words(Instant.ofEpochSecond(it), app.zone, units) }.orEmpty(), credits.joinToString(" · "), density, scheme.surface.toArgb(), scheme.onSurface.toArgb(), scheme.onSurfaceVariant.toArgb())
                }
                runCatching { Postcard.send(context, picture) }.onFailure { app.say("Could not share the picture") }
            }
        }
    }
}

/** A picture of the map with a line below it, so that it still says what it is once it has left the app. */
internal object Postcard {
    private val DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    fun words(t: Instant, zone: ZoneId, units: Units) = t.atZone(zone).let { "${DAY.format(it)}, ${units.time(it)}" }

    fun make(map: Bitmap, title: String, time: String, credit: String, density: Float, ground: Int, ink: Int, faint: Int): Bitmap {
        val high = (62 * density).toInt()
        val margin = 16 * density
        val out = Bitmap.createBitmap(map.width, map.height + high, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(ground)
        c.drawBitmap(map, 0f, 0f, null)
        fun paint(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * density; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        val big = paint(17f, ink, bold = true)
        val small = paint(11f, faint)
        val clock = paint(14f, ink)
        val top = map.height + 27 * density
        c.drawText(fitted(title, big, map.width - 3 * margin - clock.measureText(time)), margin, top, big)
        c.drawText(time, map.width - margin - clock.measureText(time), top, clock)
        val name = "Material Radar"
        c.drawText(fitted(credit, small, map.width - 3 * margin - small.measureText(name)), margin, top + 20 * density, small)
        c.drawText(name, map.width - margin - small.measureText(name), top + 20 * density, small)
        return out
    }

    private fun fitted(text: String, paint: Paint, room: Float): String {
        if (paint.measureText(text) <= room) return text
        val n = paint.breakText(text, true, (room - paint.measureText("…")).coerceAtLeast(0f), null)
        return text.take(n).trimEnd() + "…"
    }

    suspend fun send(context: Context, picture: Bitmap) {
        val uri = withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "shared/radar.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The preview in the sheet needs the permission as well.
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }
}
