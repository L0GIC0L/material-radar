@file:OptIn(ExperimentalGlanceRemoteViewsApi::class)

package com.l0gic0l.materialradar.widget

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.data.AppState
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.Nws
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.Report
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.data.WidgetSetup
import com.l0gic0l.materialradar.ui.home
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w460dp-h1500dp-xhdpi")
class WidgetTest {
    /** As a phone draws it: only the graphics chip cuts views off at their round corners. */
    @Before fun chip() { System.setProperty("robolectric.pixelCopyRenderMode", "hardware") }
    @After fun back() { System.clearProperty("robolectric.pixelCopyRenderMode") }

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = UiPrefs(dynamicColor = false)

    private fun facts(at: Instant = Fixtures.recorded, prefs: UiPrefs = this.prefs, setup: WidgetSetup = WidgetSetup(), place: Place? = home, warned: Boolean = false, known: Boolean = true) =
        Facts(place, Report(home.at, Fixtures.pittsburgh.takeIf { known }, alerts = if (warned) Nws.parseAlerts(Fixtures.text("weather/alerts.json")).filter { it.event == "Winter Storm Warning" } else emptyList()), prefs, Fixtures.us, setup, at)

    /** The widget as the home screen would show it. */
    private suspend fun view(size: DpSize, content: @Composable () -> Unit): View {
        val parent = FrameLayout(context)
        val v = GlanceRemoteViews().compose(context, size, content = content).remoteViews.apply(context, parent)
        parent.addView(v)
        val d = context.resources.displayMetrics.density
        val (w, h) = (size.width.value * d).toInt() to (size.height.value * d).toInt()
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        return parent
    }

    private fun View.texts(): List<String> = when (this) { is TextView -> listOf(text.toString()); is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).texts() }; else -> emptyList() }

    /** Several widgets on one sheet, on a wallpaper. */
    private suspend fun sheet(name: String, vararg all: Pair<DpSize, Facts>) = sheet(name, all.map { (size, facts) -> view(size) { WeatherWidgetContent(facts) } })

    private fun sheet(name: String, views: List<View>) {
        val d = context.resources.displayMetrics.density
        val gap = (12 * d).toInt()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val all = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF6C7F92.toInt()); setPadding(gap, gap, gap, 0) }
        for (v in views) all.addView(v, LinearLayout.LayoutParams(v.width, v.height).apply { bottomMargin = gap })
        activity.setContentView(ScrollView(activity).apply { addView(all) })
        shadowOf(Looper.getMainLooper()).idle()
        all.captureRoboImage("src/test/screenshots/$name.png")
    }

    private val small = DpSize(130.dp, 102.dp)
    private val wide = DpSize(300.dp, 102.dp)
    private val square = DpSize(160.dp, 220.dp)
    private val large = DpSize(340.dp, 260.dp)
    private val huge = DpSize(400.dp, 420.dp)

    @Test fun sizes() = runTest {
        val day = Instant.parse("2026-12-23T17:20:00Z")
        sheet("widget_sizes", small to facts(day), wide to facts(day), square to facts(day), large to facts(day, warned = true), huge to facts())
    }

    @Test fun dark() = runTest {
        RuntimeEnvironment.setQualifiers("+night")
        sheet("widget_dark", small to facts(), wide to facts(), large to facts())
    }

    @Test fun plain() = runTest {
        val plain = WidgetSetup(plain = true)
        sheet("widget_plain", small to facts(setup = plain), wide to facts(setup = plain, prefs = prefs.copy(icons = IconStyle.LINE)), square to facts(setup = plain), large to facts(setup = plain, prefs = prefs.copy(icons = IconStyle.THEME)))
    }

    @Test fun largeLetters() = runTest {
        RuntimeEnvironment.setFontScale(1.6f)
        sheet("widget_letters", small to facts(), wide to facts(), square to facts(), large to facts())
    }

    /** The lines of text that got less height than they need. */
    private fun View.cut(): List<String> = when (this) {
        is TextView -> if (layout == null || height < layout.height + paddingTop + paddingBottom) listOf("$text") else emptyList()
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).cut() }
        else -> emptyList()
    }

    @Test fun noLineIsCutOffInAnySize() = runTest {
        val cut = mutableListOf<String>()
        for (letters in listOf(1f, 1.3f, 1.6f, 2f)) {
            RuntimeEnvironment.setFontScale(letters)
            for (plain in listOf(true, false)) for (w in listOf(130, 180, 260, 340)) for (h in 60..420 step 15) {
                val lines = view(DpSize(w.dp, h.dp)) { WeatherWidgetContent(facts(setup = WidgetSetup(plain = plain), warned = true)) }.cut()
                if (lines.isNotEmpty()) cut += "$w x $h, letters $letters, ${if (plain) "plain" else "sky"}: $lines"
            }
        }
        assertTrue("${cut.size} sizes:\n${cut.joinToString("\n")}", cut.isEmpty())
    }

    /** Where its name does not fit, there is at least its sign. */
    @Test fun aWarningIsNeverLeftOut() = runTest {
        val warning = "Winter Storm Warning"
        val without = mutableListOf<String>()
        for (letters in listOf(1f, 1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(letters)
            for (plain in listOf(true, false)) for (w in listOf(110, 180, 260, 367)) for (h in 60..420 step 15) {
                val v = view(DpSize(w.dp, h.dp)) { WeatherWidgetContent(facts(setup = WidgetSetup(plain = plain), warned = true)) }
                val named = warning in v.texts()
                val sign = v.find { it is ImageView && it.contentDescription == warning } != null
                if (!named && (!sign || w >= 180 && h >= 160 && letters < 1.5f)) without += "$w x $h, letters $letters, ${if (plain) "plain" else "sky"}: ${v.texts().take(4)}"
            }
        }
        assertTrue("${without.size} sizes:\n${without.joinToString("\n")}", without.isEmpty())
    }

    /** Whoever reads only the beginning of the longest common name does not know whether it is a watch or a warning. */
    @Test fun aWarningHasItsWholeNameOrOnlyItsSign() = runTest {
        val warning = "Severe Thunderstorm Warning"
        val storm = facts(warned = true).let { f -> f.copy(report = f.report!!.run { copy(alerts = alerts.map { it.copy(event = warning) }) }) }
        val radar = strip()
        val wrong = mutableListOf<String>()
        for (letters in listOf(1f, 1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(letters)
            for (w in listOf(110, 180, 260, 290, 320, 367)) for (h in listOf(60, 102, 150, 220, 343)) for (weather in listOf(true, false)) {
                val v = view(DpSize(w.dp, h.dp)) { if (weather) WeatherWidgetContent(storm) else RadarWidgetContent(storm, radar) }
                val name = v.find { it is TextView && it.text.toString() == warning } as TextView?
                val sign = v.find { it is ImageView && it.contentDescription == warning } != null
                if (if (name == null) !sign else (0 until name.layout.lineCount).any { name.layout.getEllipsisCount(it) > 0 }) wrong += "${if (weather) "weather" else "radar"} $w x $h, letters $letters: ${v.texts().take(3)}"
            }
        }
        assertTrue("${wrong.size} sizes:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }

    /** White letters cannot be read on the sun or the moon, so those make way. */
    @Test fun aWarningIsNotWrittenAcrossTheSunOrTheMoon() = runTest {
        val across = mutableListOf<String>()
        var seen = 0
        for (at in listOf(Fixtures.recorded, Instant.parse("2026-12-23T17:20:00Z"))) for (event in listOf("Winter Storm Warning", "Severe Thunderstorm Warning")) {
            val clear = degrees(at, 8.0).let { f -> f.copy(report = f.report!!.copy(alerts = facts(warned = true).report!!.alerts.map { it.copy(event = event) })) }
            for (w in 150..380 step 10) for (h in listOf(200, 330)) {
                val v = view(DpSize(w.dp, h.dp)) { WeatherWidgetContent(clear) } as ViewGroup
                val name = v.find { it is TextView && it.text.toString() == event } as TextView? ?: continue
                val box = Rect().also { name.getDrawingRect(it); v.offsetDescendantRectToMyCoords(name, it) }
                name.visibility = View.INVISIBLE
                val ground = createBitmap(v.width, v.height).also { v.draw(Canvas(it)) }
                for (line in 0 until name.lineCount) {
                    val columns = (name.layout.getLineLeft(line).toInt() until name.layout.getLineRight(line).toInt() step 4).map { x ->
                        (name.layout.getLineTop(line) until name.layout.getLineBottom(line)).map { y -> ColorUtils.calculateLuminance(ground.getPixel(box.left + x, box.top + y)) }.average()
                    }
                    seen++
                    if (columns.max() > columns.sorted()[columns.size / 2] + 0.15) across += "$w x $h, \"$event\", ${if (at == Fixtures.recorded) "night" else "day"}"
                }
            }
        }
        assertTrue("only $seen", seen > 100)
        assertTrue("${across.size} sizes:\n${across.joinToString("\n")}", across.isEmpty())
    }

    /** A row of the home screen is about 90 dp high on many phones. Beside the number the name would lie on the moon. */
    @Test fun inOneRowTheNameStandsAboveTheNumber() = runTest {
        for (plain in listOf(true, false)) assertEquals(listOf("Pittsburgh", "47°"), view(DpSize(300.dp, 90.dp)) { WeatherWidgetContent(facts(setup = WidgetSetup(plain = plain))) }.texts().take(2))
    }

    @Test fun warned() = runTest {
        val plain = WidgetSetup(plain = true)
        val rows = listOf(70, 90).map { DpSize(300.dp, it.dp) }
        sheet("widget_rows", *rows.flatMap { listOf(it to facts(), it to facts(warned = true), it to facts(warned = true, setup = plain)) }.toTypedArray())
        sheet("widget_warned", small to facts(warned = true), wide to facts(warned = true), square to facts(warned = true), square to facts(warned = true, setup = plain), DpSize(180.dp, 200.dp) to facts(warned = true), DpSize(180.dp, 200.dp) to facts(warned = true, setup = plain), DpSize(367.dp, 343.dp) to facts(warned = true))
    }

    /** A clear sky at [at] over a place with this many degrees, in Celsius. */
    private fun degrees(at: Instant, warm: Double, setup: WidgetSetup = WidgetSetup()): Facts {
        val f = Fixtures.pittsburgh
        return facts(at, setup = setup).copy(report = Report(home.at, f.copy(hours = f.hours.map { it.copy(temp = warm, code = 0, cloud = 0) }, now = f.now.copy(temp = warm, code = 0, cloud = 0))))
    }

    /** The sun and the moon stand in the last third. */
    @Test fun aLongNumberEndsBeforeTheSun() = runTest {
        val noon = Instant.parse("2026-12-23T17:20:00Z")
        val squares = listOf(150, 165, 180, 200).map { DpSize(it.dp, it.dp) }
        sheet("widget_squares", *listOf(squares[0], squares[2]).flatMap { listOf(it to degrees(noon, 38.9), it to degrees(Fixtures.recorded, -24.0), it to degrees(noon, 38.9, WidgetSetup(plain = true))) }.toTypedArray())
        for (size in squares) for ((warm, says) in listOf(38.9 to "102°", -24.0 to "−11°", 20.0 to "68°")) {
            val v = view(size) { WeatherWidgetContent(degrees(noon, warm)) }
            val number = v.find { it is TextView && it.text.toString() == says }!!
            val right = generateSequence(number) { it.parent as? View }.sumOf { it.left } + number.width
            assertTrue("$says ends at $right of ${v.width}", right <= v.width * 0.7f)
        }
    }

    @Test fun saysWhatIsMissing() = runTest {
        assertEquals(listOf("Tap to add a place"), view(small) { WeatherWidgetContent(facts(place = null)) }.texts())
        assertEquals(listOf("Pittsburgh: no forecast yet"), view(small) { WeatherWidgetContent(facts(known = false)) }.texts())
    }

    @Test fun showsNowTheHoursAndTheDays() = runTest {
        val texts = view(huge) { WeatherWidgetContent(facts()) }.texts()
        assertTrue("$texts", listOf("Pittsburgh", "47°", "Clear", "8 PM", "Wed", "Thu").all { it in texts })
        val little = view(small) { WeatherWidgetContent(facts()) }.texts()
        assertTrue("$little", "Wed" !in little && "47°" in little)
    }

    /** Land, water and a road, and a storm that crosses them within the hour. */
    private fun strip(w: Int = 380, h: Int = 300, dark: Boolean = true, frames: Int = 7, scale: Float = 2f): Strip {
        fun picture(s: Float, paint: Canvas.() -> Unit) = Bitmap.createBitmap((w * s).toInt(), (h * s).toInt(), Bitmap.Config.ARGB_8888).also { Canvas(it).apply { scale(s, s); paint() } }
        fun ink(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
        val map = picture(scale) {
            drawColor(if (dark) 0xFF1B1D24.toInt() else 0xFFF3F4FA.toInt())
            drawCircle(w * 0.1f, 0f, h * 0.5f, ink(if (dark) 0xFF0D1017 else 0xFFD6DDF0))
            drawLine(0f, h * 0.8f, w.toFloat(), h * 0.3f, ink(if (dark) 0xFF4A4D57 else 0xFFB9BDC9).apply { strokeWidth = 1.5f })
        }
        val newest = Fixtures.recorded.epochSecond - 180
        return Strip(map, (frames - 1 downTo 0).map { i ->
            Shot(newest - i * 600, picture(1f) {
                val x = w * (0.72f - i * 0.07f)
                for ((r, c) in listOf(0.30f to 0xD90B880F, 0.20f to 0xD9E8D21D, 0.11f to 0xD9E0301E)) drawOval(x - w * r / 2, h * (0.5f - r), x + w * r / 2, h * (0.5f + r), ink(c))
            })
        }, "NOAA", dark)
    }

    @Test fun radar() = runTest {
        RuntimeEnvironment.setQualifiers("+night")
        val small = DpSize(150.dp, 150.dp)
        val f = facts()
        sheet("widget_radar", listOf(view(DpSize(380.dp, 300.dp)) { RadarWidgetContent(f, strip()) }, view(small) { RadarWidgetContent(f, strip()) }, view(DpSize(300.dp, 110.dp)) { RadarWidgetContent(facts(warned = true), strip()) }))
        RuntimeEnvironment.setQualifiers("+notnight")
        sheet("widget_radar_light", listOf(
            view(DpSize(380.dp, 200.dp)) { RadarWidgetContent(f, strip(dark = false)) }, view(small) { RadarWidgetContent(facts(warned = true), strip(dark = false)) },
            view(DpSize(300.dp, 140.dp)) { RadarWidgetContent(f, null) }, view(DpSize(300.dp, 140.dp)) { RadarWidgetContent(f, strip(frames = 0, dark = false)) }, view(small) { RadarWidgetContent(facts(place = null), null) },
        ))
    }

    private fun View.find(what: (View) -> Boolean): View? = if (what(this)) this else (this as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { g.getChildAt(it).find(what) } }

    @Test fun theRadarPlaysItsLastHour() = runTest {
        val v = view(large) { RadarWidgetContent(facts(), strip()) }
        val loop = v.find { it is ViewFlipper } as ViewFlipper
        assertTrue(loop.isAutoStart)
        val times = loop.texts()
        assertEquals("the newest is there at once, and rests at the end", "12:17 AM", times.first())
        assertEquals(listOf("12:17 AM", "11:17 PM", "11:27 PM", "11:37 PM", "11:47 PM", "11:57 PM", "12:07 AM", "12:17 AM", "12:17 AM"), times)
        assertNull("a single one has nothing to play", view(large) { RadarWidgetContent(facts(), strip(frames = 1)) }.find { it is ViewFlipper })
    }

    @Test fun theRadarSaysWhenItIsOld() = runTest {
        val texts = view(large) { RadarWidgetContent(facts(at = Fixtures.recorded.plusSeconds(3 * 3600)), strip()) }.texts()
        assertTrue("$texts", "3 h ago" in texts && "12:17 AM" !in texts)
        assertTrue("The radar is on its way" in view(large) { RadarWidgetContent(facts(), null) }.texts())
        assertTrue("No radar right now" in view(large) { RadarWidgetContent(facts(), strip(frames = 0)) }.texts())
        assertTrue("Tap to add a place" in view(large) { RadarWidgetContent(facts(place = null), null) }.texts())
    }

    @Test fun theMapOfTheRadarNamesItsPlace() {
        val style = sceneOf(context, AppState(places = listOf(home)), WidgetSetup(), 300, 200)!!.style
        assertTrue(style.contains(""""label":"Pittsburgh""""))
    }

    /** Android turns down a widget whose pictures take too much memory, and shows nothing at all. */
    @Test fun thePicturesOfTheRadarStayWithinTheLimit() = runTest {
        val limit = 12_000_000L
        val (sharp, coarse) = scales(700, 450, 7, 2.75f, limit)
        val s = strip(700, 450, scale = sharp)
        val frames = s.frames.map { Shot(it.time, Bitmap.createScaledBitmap(it.picture, (700 * coarse).toInt(), (450 * coarse).toInt(), true)) }
        val used = memory(DpSize(700.dp, 450.dp)) { RadarWidgetContent(facts(), Strip(s.map, frames, "NOAA", true)) }
        assertTrue("$used", used in 1_000_000..limit.toInt())
    }

    /** Upright and lying, outside and inside, at a height that leaves the most room for the sky. */
    @Test fun aHugeForecastFitsOnBothScreensOfAFoldable() = runTest {
        RuntimeEnvironment.setQualifiers("w840dp-h701dp-420dpi")
        val used = listOf(DpSize(380.dp, 300.dp), DpSize(780.dp, 300.dp), DpSize(800.dp, 300.dp), DpSize(660.dp, 300.dp)).map { memory(it) { WeatherWidgetContent(facts()) } }
        assertTrue("$used", used.sum() in 1_000_000..Widgets.limit(context).toInt())
    }

    /** What the pictures of a widget take when it is drawn for one size. */
    private suspend fun memory(size: DpSize, content: @Composable () -> Unit) =
        RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(GlanceRemoteViews().compose(context, size, content = content).remoteViews) as Int

    @Test fun widgetsComeGoAndMoveToANewPhone() {
        val mine = WidgetSetup(place = "a", plain = true)
        val s = AppState(widgets = mapOf(3 to mine))
        assertEquals("what was set stays", mapOf(3 to mine, 4 to WidgetSetup()), s.withWidgets(listOf(3, 4)).widgets)
        assertEquals(emptyMap<Int, WidgetSetup>(), s.withoutWidgets(listOf(3, 9)).widgets)
        // Numbers may be handed out crosswise.
        val two = s.withWidgets(listOf(4))
        assertEquals(mapOf(4 to mine, 3 to WidgetSetup()), two.renumbered(listOf(3, 4), listOf(4, 3)).widgets)
        assertEquals("unknown ones are left out", mapOf(8 to mine), s.renumbered(listOf(3, 5), listOf(8, 9)).widgets)
    }
}
