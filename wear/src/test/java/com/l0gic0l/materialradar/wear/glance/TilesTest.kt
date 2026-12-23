package com.l0gic0l.materialradar.wear.glance

import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DeviceParametersBuilders.SCREEN_SHAPE_ROUND
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.expression.VersionBuilders.VersionInfo
import androidx.wear.tiles.RequestBuilders.ResourcesRequest
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.renderer.TileRenderer
import androidx.wear.tiles.testing.TestTileClient
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.common.util.concurrent.ListenableFuture
import com.l0gic0l.materialradar.core.LatLon
import com.l0gic0l.materialradar.data.AccentColor
import com.l0gic0l.materialradar.data.MapStyle
import com.l0gic0l.materialradar.data.Place
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.away
import com.l0gic0l.materialradar.ui.home
import com.l0gic0l.materialradar.wear.LARGE
import com.l0gic0l.materialradar.wear.SMALL
import com.l0gic0l.materialradar.wear.TestWatch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The tiles, drawn by what draws them on a watch. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestWatch::class, qualifiers = LARGE)
class TilesTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestWatch>()

    @Before fun noWorkOnItsOwn() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.weather.setPrefs { UiPrefs(dynamicColor = false) }
    }

    private class Answer(val tile: Tile, val pictures: ResourceBuilders.Resources)

    private fun know(vararg down: String, place: Place = home) = runBlocking { app.answers.down += down; app.weather.addPlace(place); app.weather.refreshAll() }
    private fun at(day: Int, hour: Int, minute: Int = 0): Instant = LocalDate.of(2026, 12, day).atTime(hour, minute).atZone(ZoneId.of("America/New_York")).toInstant()

    /** The watch, with a system that knows the tiles of version 1.[minor]. */
    private fun device(minor: Int = 600): DeviceParameters {
        val c = app.resources.configuration
        return DeviceParameters.Builder().setScreenWidthDp(c.screenWidthDp).setScreenHeightDp(c.screenHeightDp).setScreenDensity(app.resources.displayMetrics.density).setFontScale(c.fontScale)
            .setScreenShape(SCREEN_SHAPE_ROUND).setDevicePlatform(DEVICE_PLATFORM_WEAR_OS).setRendererSchemaVersion(VersionInfo.Builder().setMajor(1).setMinor(minor).build()).build()
    }

    private fun ask(tile: Class<out PlaceTile>, system: DeviceParameters = device()): Answer {
        val request = TileRequest.Builder().setDeviceConfiguration(system).build()
        val answer = runBlocking { Robolectric.buildService(tile).create().get().answer(request) }
        return Answer(answer, request.scope.collectResources())
    }

    private fun Answer.layout(time: Instant): LayoutElementBuilders.Layout {
        val t = time.toEpochMilli()
        fun length(e: androidx.wear.protolayout.TimelineBuilders.TimelineEntry) = e.validity?.let { it.endMillis - it.startMillis } ?: Long.MAX_VALUE
        return tile.tileTimeline!!.timelineEntries.filter { e -> e.validity.let { it == null || t in it.startMillis until it.endMillis } }.minBy(::length).layout!!
    }

    /** Draws it as it looks at that [time]. The [first] tiles leave room above and below the letters, as views of text do unless told otherwise. */
    private fun Answer.draw(time: Instant = app.time, name: String? = null, first: Boolean = false): View {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val screen = FrameLayout(activity).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        activity.setContentView(screen)
        TileRenderer(activity, Executor { it.run() }) {}.inflateAsync(layout(time), pictures, screen).get()
        if (first) screen.all().filterIsInstance<TextView>().forEach { it.includeFontPadding = true }
        ShadowLooper.idleMainLooper()
        fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        screen.measure(exactly(screen.width), exactly(screen.height))
        screen.layout(screen.left, screen.top, screen.right, screen.bottom)
        // As right before a screen is drawn.
        screen.all().filterIsInstance<TextView>().forEach { it.onPreDraw() }
        if (name != null) screen.captureRoboImage("src/test/screenshots/wear_tile_$name.png", RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(applyDeviceCrop = true)))
        return screen
    }

    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.children?.flatMap { it.all() }?.toList() ?: emptyList())
    private fun View.words() = all().filterIsInstance<TextView>().map { it.text.toString() }

    /** Nothing may be cut off by the round edge, or end in dots. */
    private fun View.assertAllFits() {
        val r = width / 2f
        for (v in all().filterIsInstance<TextView>()) for (line in 0 until v.layout.lineCount) {
            val at = IntArray(2).also(v::getLocationInWindow)
            val wide = v.layout.getLineMax(line)
            val left = at[0] + (v.width - wide) / 2
            val top = at[1] + v.totalPaddingTop + v.layout.getLineTop(line)
            val high = v.layout.getLineBottom(line) - v.layout.getLineTop(line)
            for (x in listOf(left, left + wide)) for (y in listOf(top + high * 0.25f, top + high * 0.75f)) assertTrue("${v.text} at $x, $y", Math.hypot((x - r).toDouble(), (y - height / 2f).toDouble()) <= r)
            assertEquals("${v.text} is cut off", 0, v.layout.getEllipsisCount(line))
        }
        val hour = all().filterIsInstance<TextView>().firstOrNull { Regex("\\d+[AP]M").matches(it.text) } ?: return
        val shelf = generateSequence<View>(hour) { it.parent as? View }.first { it.background != null }
        val at = IntArray(2).also(shelf::getLocationInWindow)
        val end = shelf.height / 2f
        val out = Math.hypot((at[0] + end - r).toDouble(), (at[1] + end - height / 2f).toDouble()) + end - r
        assertTrue("the round ends of the shelf reach $out pixels beyond the edge", out <= 1)
    }

    @Test fun theWeatherNowAndTheNextHours() {
        know("alerts")
        val view = ask(WeatherTile::class.java).draw(name = "weather")
        val words = view.words()
        assertEquals(listOf("Pittsburgh", "47°", "Clear", "↑59°", "↓30°"), words.take(5))
        assertEquals(listOf("8PM", "46°", "9PM", "46°", "10PM", "44°", "11PM", "44°"), words.drop(5))
        view.assertAllFits()
    }

    @Test fun aWarningComesFirst() {
        know()
        val view = ask(WeatherTile::class.java).draw(name = "warning")
        assertTrue(view.words().toString(), "Tornado Warning" in view.words())
        assertTrue("and there is no room for the rest", "Clear" !in view.words())
        view.assertAllFits()
    }

    @Config(qualifiers = SMALL)
    @Test fun alsoOnASmallWatch() {
        know("alerts")
        ask(WeatherTile::class.java).draw(name = "weather_small").assertAllFits()
        val days = ask(DaysTile::class.java).draw(name = "days_small")
        days.assertAllFits()
        assertTrue("four days with their chance of rain", days.words().containsAll(listOf("Today", "Wed", "Thu", "Fri", "94%")))
    }

    @Config(qualifiers = SMALL, fontScale = 1.24f)
    @Test fun alsoWithLargeLetters() {
        know("alerts")
        val view = ask(WeatherTile::class.java).draw(name = "weather_small_large")
        assertTrue(view.words().toString(), view.words().containsAll(listOf("47°", "Clear", "8PM", "9PM")))
        view.assertAllFits()
        ask(DaysTile::class.java).draw(name = "days_small_large").assertAllFits()
    }

    /** Before version 1.200, on Wear OS 3. */
    private fun onTheFirstTiles(size: String) {
        know("alerts")
        val view = ask(WeatherTile::class.java, device(0)).draw(name = "weather_first_$size", first = true)
        assertTrue(view.words().toString(), view.words().containsAll(listOf("Pittsburgh", "47°", "Clear", "8PM", "9PM")))
        view.assertAllFits()
        ask(DaysTile::class.java, device(0)).draw(name = "days_first_$size", first = true).assertAllFits()
    }

    @Test fun lettersWithRoomAroundThem() = onTheFirstTiles("large")

    @Config(qualifiers = SMALL)
    @Test fun lettersWithRoomAroundThemOnASmallWatch() = onTheFirstTiles("small")

    @Config(qualifiers = SMALL, fontScale = 1.24f)
    @Test fun largeLettersWithRoomAroundThem() = onTheFirstTiles("small_large")

    /** Hours may pass before the system asks again. */
    @Test fun theWeatherGoesOnByItself() {
        know("alerts")
        val tile = ask(WeatherTile::class.java)
        assertEquals("46°", tile.draw(at(22, 20, 30)).words()[1])
        val later = tile.draw(at(23, 0, 10)).words()
        assertEquals("as it is in the middle of that hour", "42°", later[1])
        assertEquals("nothing new has come for hours", "Updated 5 h ago", later[3])
        assertEquals("1AM", later[4])
    }

    @Test fun afterMidnightItIsTheNextDay() {
        app.time = at(22, 23, 30)
        know("alerts")
        val later = ask(WeatherTile::class.java).draw(at(23, 0, 10), "weather_later").words()
        assertEquals("the high and the low of the new day", listOf("↑60°", "↓39°"), later.slice(3..4))
        assertEquals("1AM", later[5])
    }

    @Test fun byDay() {
        app.time = at(24, 12, 30)
        know("alerts")
        ask(WeatherTile::class.java).draw(name = "weather_day").assertAllFits()
    }

    /** Also the picture in the watch's list of tiles, res/drawable-nodpi/tile_weather.jpg. */
    @Test fun inTheSun() {
        app.time = at(25, 14, 30)
        know("alerts")
        val view = ask(WeatherTile::class.java).draw(name = "weather_sun")
        assertTrue(view.words().toString(), "Sunny" in view.words())
        view.assertAllFits()
    }

    @Test fun inTheRain() {
        app.time = at(23, 14, 30)
        know("alerts")
        ask(WeatherTile::class.java).draw(name = "weather_rain").assertAllFits()
    }

    /** The longest there are, on the smallest watch. */
    @Config(qualifiers = SMALL)
    @Test fun withLongWords() {
        app.time = at(24, 12, 30)
        runBlocking { app.weather.addPlace(home.copy(name = "Rancho Santa Margarita")); app.weather.refreshAll() }
        val view = ask(WeatherTile::class.java).draw(name = "weather_long")
        val dots = view.all().filterIsInstance<TextView>().filter { it.layout.getEllipsisCount(0) > 0 }.map { it.text.toString() }
        assertEquals("only the name may end in dots", listOf("Rancho Santa Margarita"), dots)
    }

    @Test fun theDays() {
        know("alerts")
        val tile = ask(DaysTile::class.java)
        val view = tile.draw(name = "days")
        val words = view.words()
        assertEquals("Pittsburgh", words[0])
        assertEquals(listOf("Today", "Wed", "Thu", "Fri", "Sat"), words.filter { it in listOf("Today", "Wed", "Thu", "Fri", "Sat", "Sun") })
        assertTrue(words.toString(), words.containsAll(listOf("59°", "30°", "60°", "39°", "94%")))
        view.assertAllFits()
        val tomorrow = tile.draw(at(23, 9)).words()
        assertEquals("after midnight the next day is today", listOf("Today", "Thu"), tomorrow.filter { it in listOf("Today", "Wed", "Thu") })
        assertTrue("60°" in tomorrow)
    }

    /** The widest numbers there are. */
    private fun extremes() {
        app.forecast = { json ->
            listOf("temperature_2m_min" to "-23.6", "temperature_2m_max" to "40.3", "precipitation_probability_max" to "100").fold(json) { s, (name, value) ->
                Regex("(\"$name\":)\\[[^]]*]").replace(s) { m -> m.groupValues[1] + m.value.substringAfter(':').replace(Regex("[-0-9.]+|null"), value) }
            }
        }
        know("alerts")
        val view = ask(DaysTile::class.java).draw(name = "days_wide_${app.resources.configuration.screenWidthDp}")
        assertTrue(view.words().toString(), view.words().containsAll(listOf("−10°", "105°", "100%")))
        view.assertAllFits()
    }

    @Test fun wideNumbersOnALargeWatch() = extremes()

    @Config(qualifiers = SMALL)
    @Test fun wideNumbersOnASmallWatch() = extremes()

    @Test fun anOldForecastSaysSo() {
        know("alerts")
        app.time = at(23, 1, 30)
        assertTrue("Updated 6 h ago" in ask(WeatherTile::class.java).draw(name = "weather_old").words())
    }

    /** What a call to the service of a tile gives, which answers on the main thread. */
    private fun <T> ListenableFuture<T>.answer(): T {
        for (i in 1..500) { if (isDone) break; ShadowLooper.idleMainLooper(); Thread.sleep(10) }
        return get(1, TimeUnit.SECONDS)
    }

    /** They ask for the tile first and then for the pictures on it. Newer ones get both at once. */
    @Test fun watchesWithAnOlderSystemGetThePicturesToo() {
        know("alerts")
        fetchRadar()
        for (tile in listOf(WeatherTile(), DaysTile(), RadarTile())) {
            val system = TestTileClient(tile, Executor { it.run() })
            val answer = system.requestTile(TileRequest.Builder().setDeviceConfiguration(device(200)).build()).answer()
            val pictures = system.requestTileResourcesAsync(ResourcesRequest.Builder().setDeviceConfiguration(device(200)).setVersion(answer.resourcesVersion).build()).answer()
            val wanted = ask(tile.javaClass).pictures.idToImageMapping.keys
            assertTrue(wanted.isNotEmpty())
            assertEquals("${tile.javaClass.simpleName} for “${answer.resourcesVersion}”", wanted, pictures.idToImageMapping.keys)
        }
    }

    /** On an older system the button is drawn in another way, and has less room for its words. */
    private fun nowhere() {
        for (tile in listOf(WeatherTile::class.java, DaysTile::class.java, RadarTile::class.java)) for (minor in listOf(200, 600)) {
            val view = ask(tile, device(minor)).draw(name = "no_place_${app.resources.configuration.screenWidthDp}_$minor")
            assertEquals("${tile.simpleName} on 1.$minor", "Where are you?", view.words()[0])
            view.assertAllFits()
        }
    }

    @Test fun asksForAPlace() = nowhere()

    @Config(qualifiers = SMALL, fontScale = 1.24f)
    @Test fun asksForAPlaceOnASmallWatchInLargeLetters() = nowhere()

    @Test fun beforeThereIsAnythingToShow() {
        nowhere()
        assertEquals(0, waiting().size)
        app.weather.addPlace(home)
        assertTrue("The weather is on its way" in ask(WeatherTile::class.java).draw(name = "no_weather").words())
        assertTrue("The weather is on its way" in ask(DaysTile::class.java).draw().words())
        assertTrue("The radar is on its way" in ask(RadarTile::class.java).draw().words())
        assertEquals("asking three times makes one job of each kind", setOf(Refresh.NAME, Refresh.RADAR), waiting())
    }

    private fun waiting() = listOf(Refresh.NAME, Refresh.RADAR).filter { n -> WorkManager.getInstance(app).getWorkInfosForUniqueWork(n).get().any { it.state == WorkInfo.State.ENQUEUED } }.toSet()

    @Test fun asksForNewsOnlyWhenItIsOld() {
        know()
        ask(WeatherTile::class.java)
        ask(DaysTile::class.java)
        assertEquals(emptySet<String>(), waiting())
        app.time = app.time.plusSeconds(3600)
        assertTrue("what is known is shown all the same", "46°" in ask(WeatherTile::class.java).draw().words())
        assertEquals(setOf(Refresh.NAME), waiting())
    }

    private fun fetchRadar() = runBlocking { TestListenableWorkerBuilder<Refresh>(app, workDataOf(Refresh.RADAR to true)).build().doWork() }

    @Test fun theRadarAroundThePlace() {
        know("alerts")
        ask(RadarTile::class.java)
        assertEquals(setOf(Refresh.RADAR), waiting())
        fetchRadar()
        val view = ask(RadarTile::class.java).draw(name = "radar")
        assertEquals("Pittsburgh", view.words()[0])
        assertTrue(view.words().toString(), "7:20 PM" in view.words())
        assertTrue("whose data it is", view.words().any { "NOAA" in it && "OpenStreetMap" in it })
        view.assertAllFits()
        val picture = view.all().filterIsInstance<ImageView>().maxBy { it.width }.drawable.toBitmap()
        val colors = (0 until picture.width step 6).flatMap { x -> (0 until picture.height step 6).map { y -> picture.getPixel(x, y) } }
        fun near(c: Int, to: Int) = listOf(16, 8, 0).all { abs((c shr it and 255) - (to shr it and 255)) < 6 }
        assertTrue("land", colors.count { near(it, 0xFF20262B.toInt()) } > 100)
        assertTrue("and rain", colors.count { (it shr 8 and 255) > 110 && (it shr 8 and 255) > (it and 255) + 30 } > 100)
        app.time = app.time.plusSeconds(3 * 3600)
        assertTrue("when that is hours old, it says so", "3 h ago" in ask(RadarTile::class.java).draw(name = "radar_old").words())
    }

    private fun radar(name: String, place: Place = home, map: MapStyle = MapStyle.THEME): View {
        app.weather.setPrefs { copy(radar = this.radar.copy(map = map)) }
        know("alerts", place = place)
        ask(RadarTile::class.java)
        fetchRadar()
        return ask(RadarTile::class.java).draw(name = name)
    }

    /** Whoever gives data away wants to be named, so no name may be cut off. */
    private fun View.assertNames(vararg sources: String) {
        assertAllFits()
        val said = words().joinToString(" ").replace('\u00A0', ' ')
        for (s in sources) assertTrue("$s in $said", s in said)
    }

    @Config(qualifiers = SMALL)
    @Test fun aSmallWatchNamesItsSourcesToo() = radar("radar_small").assertNames("NOAA", "© OpenStreetMap")

    private val london = Place("2643743", "London", "England", LatLon(51.51, -0.13), "GB", "Europe/London")

    @Config(qualifiers = SMALL, fontScale = 1.24f)
    @Test fun allSourcesInLargeLetters() = radar("radar_small_large", london, MapStyle.SATELLITE).assertNames("RainViewer", "© OpenStreetMap", "EOX", "Copernicus")

    @Test fun legibleOnAnyMap() {
        fun light(c: Int) = ColorUtils.calculateLuminance(c)
        for ((map, land) in listOf(MapStyle.THEME to 0xFF20262B.toInt(), MapStyle.LIGHT to 0xFFF2F4F7.toInt())) {
            app.land = land
            val view = radar("radar_${map.name.lowercase()}", map = map)
            val picture = view.all().filterIsInstance<ImageView>().maxBy { it.width }.drawable.toBitmap(view.width, view.height)
            for (v in view.all().filterIsInstance<TextView>()) {
                val at = IntArray(2).also(v::getLocationInWindow)
                val below = (at[0] until at[0] + v.width step 3).flatMap { x -> (at[1] until at[1] + v.height step 3).map { y -> light(picture.getPixel(x, y) or 0xFF000000.toInt()) } }.average()
                val (dim, bright) = listOf(below, light(v.currentTextColor)).sorted()
                val contrast = (bright + 0.05) / (dim + 0.05)
                assertTrue("${v.text} on a ${map.label} map: ${(contrast * 10).roundToInt() / 10.0}", contrast >= 4.5)
            }
        }
    }

    /** Rain from somewhere else would be worse than none. */
    @Test fun theRadarOfNoOtherPlace() {
        know()
        ask(RadarTile::class.java)
        fetchRadar()
        app.weather.addPlace(away)
        app.weather.orderPlaces(listOf(away.id, home.id))
        assertTrue("The radar is on its way" in ask(RadarTile::class.java).draw().words())
    }

    @Test fun aTapOpensWhatItShows() {
        know()
        ask(RadarTile::class.java)
        fetchRadar()
        fun opens(tile: Class<out PlaceTile>): Map<String, Any?> {
            val root = ask(tile).layout(app.time).root as LayoutElementBuilders.Box
            val start = (root.modifiers!!.clickable!!.onClick as ActionBuilders.LaunchAction).androidActivity!!
            assertEquals("com.l0gic0l.materialradar.wear.MainActivity", start.className)
            assertEquals(app.packageName, start.packageName)
            return start.keyToExtraMapping.mapValues { (_, v) -> (v as? ActionBuilders.AndroidBooleanExtra)?.value ?: (v as ActionBuilders.AndroidStringExtra).value }
        }
        assertEquals(mapOf("radar" to false, "place" to home.id), opens(WeatherTile::class.java))
        assertEquals(mapOf("radar" to false, "place" to home.id), opens(DaysTile::class.java))
        assertEquals(mapOf("radar" to true, "place" to home.id), opens(RadarTile::class.java))
    }

    /** What is sent to the system at once has to stay below a megabyte, and other tiles may be sent at the same time. */
    @Test fun isSmallEnoughToBeSent() {
        know()
        ask(RadarTile::class.java)
        fetchRadar()
        for (tile in listOf(WeatherTile::class.java, DaysTile::class.java, RadarTile::class.java)) {
            val pictures = ask(tile).pictures
            val bytes = pictures.idToImageMapping.values.sumOf { it.inlineResource?.data?.size ?: 0 }
            println("${tile.simpleName}: ${pictures.idToImageMapping.size} pictures, $bytes bytes")
            assertTrue("${tile.simpleName}: $bytes", bytes in 1..300_000)
        }
    }

    /** The colors of the settings, unless the watch face has any to give. */
    @Test fun wearsTheColorsOfTheApp() {
        know("alerts")
        fun ink() = ask(DaysTile::class.java).draw().all().filterIsInstance<TextView>().first { it.text.toString() == "94%" }.currentTextColor
        val before = ink()
        app.weather.setPrefs { copy(accent = AccentColor.entries.last { it != accent && it != AccentColor.CUSTOM }) }
        assertNotEquals(before, ink())
    }

    @Test fun theListOfTilesHasThemAll() {
        val found = app.packageManager.queryIntentServices(Intent("androidx.wear.tiles.action.BIND_TILE_PROVIDER").setPackage(app.packageName), PackageManager.GET_META_DATA).map { it.serviceInfo }
        assertEquals(setOf("WeatherTile", "DaysTile", "RadarTile"), found.map { it.name.substringAfterLast('.') }.toSet())
        for (info in found) {
            assertEquals("com.google.android.wearable.permission.BIND_TILE_PROVIDER", info.permission)
            assertTrue("${info.name} has a name, says what it shows, and has a picture", info.labelRes != 0 && info.descriptionRes != 0 && info.metaData.getInt("androidx.wear.tiles.PREVIEW") != 0)
        }
    }
}
