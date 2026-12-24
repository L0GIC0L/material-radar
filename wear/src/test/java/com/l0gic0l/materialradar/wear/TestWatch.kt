package com.l0gic0l.materialradar.wear

import android.graphics.Bitmap
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.Web
import com.l0gic0l.materialradar.radar.Viewport
import com.l0gic0l.materialradar.ui.StormWeb
import java.time.Instant

/** The app as it runs on a watch, with recorded answers from the services at the time of the recording. */
internal class TestWatch : WatchApp() {
    var time: Instant = Fixtures.recorded
    val answers by lazy { StormWeb { time.epochSecond } }

    /** How often tiles and complications were told that there is something new. */
    var redrawn = 0

    /** The styles in which maps were drawn. */
    val maps = mutableListOf<String>()

    /** The color of the land on them. */
    var land = 0xFF20262B.toInt()

    /** What becomes of the recorded forecast before it is given out. */
    var forecast: (String) -> String = { it }

    override val web: Web = object : Web {
        override suspend fun bytes(url: String, maxAge: Int) = answers.bytes(url, maxAge).let { if ("v1/forecast" in url) forecast(it.decodeToString()).encodeToByteArray() else it }
    }
    override fun clock(): Instant = time
    override fun redraw() { redrawn++ }
    override suspend fun map(style: String, view: Viewport, scale: Float): Bitmap? = Bitmap.createBitmap((view.width * scale).toInt(), (view.height * scale).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(land); maps += style }
}
