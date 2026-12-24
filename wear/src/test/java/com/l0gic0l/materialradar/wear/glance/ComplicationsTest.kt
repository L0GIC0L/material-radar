package com.l0gic0l.materialradar.wear.glance

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.l0gic0l.materialradar.Fixtures
import com.l0gic0l.materialradar.core.Units
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.wear.LARGE
import com.l0gic0l.materialradar.wear.MainActivity
import com.l0gic0l.materialradar.wear.TestWatch
import com.l0gic0l.materialradar.wear.ui.Opening
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestWatch::class, qualifiers = LARGE)
class ComplicationsTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestWatch>()

    @Before fun noWorkOnItsOwn() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun know() = runBlocking { app.weather.addPlace(home); app.weather.refreshAll() }
    private fun at(day: Int, hour: Int, minute: Int = 0): Instant = LocalDate.of(2026, 12, day).atTime(hour, minute).atZone(java.time.ZoneId.of("America/New_York")).toInstant()

    private fun ask(source: Class<out WeatherSource>, type: ComplicationType): ComplicationDataTimeline = runBlocking { Robolectric.buildService(source).create().get().onComplicationRequest(ComplicationRequest(1, type, false))!! }
    private inline fun <reified S : WeatherSource> short() = ask(S::class.java, ComplicationType.SHORT_TEXT).defaultComplicationData as ShortTextComplicationData
    private inline fun <reified S : WeatherSource> long() = ask(S::class.java, ComplicationType.LONG_TEXT).defaultComplicationData as LongTextComplicationData
    private inline fun <reified S : WeatherSource> ranged() = ask(S::class.java, ComplicationType.RANGED_VALUE).defaultComplicationData as RangedValueComplicationData
    private fun ComplicationText?.read() = this?.getTextAt(app.resources, app.time)?.toString()

    @Test fun howWarmItIs() {
        know()
        short<TemperatureSource>().run {
            assertEquals("47°", text.read())
            assertEquals("Pittsburgh: 47°, Clear, high 59°, low 30°", contentDescription.read())
            assertNotNull(monochromaticImage)
        }
        ranged<TemperatureSource>().run {
            assertEquals("47°", text.read())
            assertEquals(listOf(30, 47, 59), listOf(min, value, max).map { Math.round(it) })
        }
        long<TemperatureSource>().run {
            assertEquals("47° Clear", text.read())
            assertEquals("↑59° ↓30°", title.read())
        }
        assertNotNull((ask(TemperatureSource::class.java, ComplicationType.MONOCHROMATIC_IMAGE).defaultComplicationData as MonochromaticImageComplicationData).monochromaticImage)
    }

    /** So that it stays right for hours, even if nothing on the watch wakes up. */
    @Test fun goesOnByItself() {
        know()
        val t = ask(TemperatureSource::class.java, ComplicationType.SHORT_TEXT)
        fun shown(at: Instant) = t.timelineEntries.filter { it.validity.start <= at && at < it.validity.end }.map { (it.complicationData as ShortTextComplicationData).text.read() }
        assertEquals(listOf("47°"), shown(at(22, 19, 30)))
        assertEquals(listOf("46°"), shown(at(22, 20, 30)))
        assertEquals(listOf("44°"), shown(at(22, 22, 5)))
        assertTrue("half a day ahead", t.timelineEntries.maxOf { it.validity.end } >= at(23, 7))
    }

    @Test fun whetherItWillRain() {
        know()
        app.time = at(23, 6)
        short<RainSource>().run {
            assertEquals("94%", text.read())
            assertEquals("Pittsburgh: chance of rain in the next 12 hours 94%", contentDescription.read())
        }
        ranged<RainSource>().run { assertEquals(listOf(0f, 94f, 100f), listOf(min, value, max)) }
        assertEquals("94%, next 12 h", long<RainSource>().text.read())
        assertEquals("Rain", long<RainSource>().title.read())
    }

    @Test fun orSnow() {
        val snowy = Fixtures.forecast { _, _ -> copy(code = 73, chance = 80) }
        val s = Robolectric.buildService(RainSource::class.java).create().get().saying(home, snowy, Fixtures.at(12), Units.forLocale(Locale.US, h24 = false))!!
        assertEquals("Snow", s.aboveLine)
        assertEquals("Pittsburgh: chance of snow in the next 12 hours 80%", s.aloud)
    }

    @Test fun howStrongTheSunIs() {
        know()
        assertEquals("after sunset", "0", short<SunSource>().text.read())
        app.time = at(24, 12)
        val index = short<SunSource>().text.read()!!.toInt()
        assertEquals("a noon in December", 2, index)
        assertEquals("Pittsburgh: UV index 2, low", short<SunSource>().contentDescription.read())
        assertEquals("UV", short<SunSource>().title.read())
        ranged<SunSource>().run { assertEquals(listOf(0f, index.toFloat(), 11f), listOf(min, Math.round(value).toFloat(), max)) }
    }

    @Test fun howWindyItIs() {
        know()
        short<WindSource>().run {
            assertEquals("6", text.read())
            assertEquals("mph", title.read())
            assertEquals("Pittsburgh: wind 6 mph from ESE, gusts 11", contentDescription.read())
        }
        assertEquals("6 mph ESE, gusts 11", long<WindSource>().text.read())
    }

    @Test fun aTapOpensThePlace() {
        know()
        val tap = shadowOf(short<TemperatureSource>().tapAction).savedIntent
        assertEquals(ComponentName(app, MainActivity::class.java), tap.component)
        assertEquals(Opening(radar = false, place = home.id), MainActivity.openingOf(tap))
        assertEquals("rain is best seen on the radar", Opening(radar = true, place = home.id), MainActivity.openingOf(shadowOf(short<RainSource>().tapAction).savedIntent))
    }

    @Test fun beforeThereIsAnythingToShow() {
        for (s in listOf(TemperatureSource::class.java, RainSource::class.java, SunSource::class.java, WindSource::class.java)) {
            val data = ask(s, ComplicationType.SHORT_TEXT).defaultComplicationData as ShortTextComplicationData
            assertEquals("--", data.text.read())
            assertEquals("Tap to add a place", data.contentDescription.read())
            assertNotNull(data.tapAction)
        }
        assertEquals("nothing to fetch either", 0, waiting())
        app.weather.addPlace(home)
        assertEquals("No weather yet", short<TemperatureSource>().contentDescription.read())
        assertEquals(1, waiting())
    }

    private fun waiting() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(Refresh.NAME).get().count { it.state == WorkInfo.State.ENQUEUED }

    /** What the manifest promises is what the watch face gets, for the list to choose from as well. */
    @Test fun keepsWhatTheManifestPromises() {
        know()
        val found = app.packageManager.queryIntentServices(Intent("android.support.wearable.complications.ACTION_COMPLICATION_UPDATE_REQUEST").setPackage(app.packageName), PackageManager.GET_META_DATA).map { it.serviceInfo }
        assertEquals(setOf("TemperatureSource", "RainSource", "SunSource", "WindSource"), found.map { it.name.substringAfterLast('.') }.toSet())
        for (info in found) {
            assertEquals("com.google.android.wearable.permission.BIND_COMPLICATION_PROVIDER", info.permission)
            assertTrue("${info.name} has a name and a picture", info.labelRes != 0 && info.icon != 0)
            @Suppress("UNCHECKED_CAST") val source = Class.forName(info.name) as Class<out WeatherSource>
            val promised = info.metaData.getString("android.support.wearable.complications.SUPPORTED_TYPES")!!.split(',').map(::type)
            for (type in ComplicationType.entries) {
                val preview: ComplicationData? = Robolectric.buildService(source).create().get().getPreviewData(type)
                if (type !in promised) { assertNull("${info.name} $type", preview); continue }
                assertEquals("${info.name}", type, preview!!.type)
                assertEquals("${info.name}", type, ask(source, type).defaultComplicationData.type)
            }
        }
    }

    private fun type(name: String) = when (name) { "SHORT_TEXT" -> ComplicationType.SHORT_TEXT; "LONG_TEXT" -> ComplicationType.LONG_TEXT; "RANGED_VALUE" -> ComplicationType.RANGED_VALUE; "ICON" -> ComplicationType.MONOCHROMATIC_IMAGE; else -> error(name) }
}
