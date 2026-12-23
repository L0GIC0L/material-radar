package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.Fixtures
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures recorded from every service for the same storms, over northeast Texas on December 23, 2026 at 0:20 UTC. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ColorKeyTest {
    private fun picture(name: String) = Pixels.decode(Fixtures.bytes("radar/$name.png"))!!
    private fun read(name: String, key: ColorKey) = picture(name).let { p -> key.read(p.argb) }
    private fun dbz(raw: Byte) = Scales.dbzAt(raw.toInt() and 0xFF)

    @Test fun theOldestServiceIsReadExactly() {
        val p = picture("iem_dbz")
        val data = Keys.iem.read(p.argb)
        val opaque = p.argb.indices.filter { p.argb[it] ushr 24 > 127 }
        assertTrue(opaque.size > 4000)
        for (i in opaque) assertEquals("pixel $i", p.argb[i] and 0xFFFFFF, Keys.iem.colorOf(data[i].toInt() and 0xFF))
        assertTrue(p.argb.indices.all { (p.argb[it] ushr 24 > 127) == (data[it].toInt() != 0) })
    }

    /** Colors on NOAA's map next to the numbers in its raw data (MergedBaseReflectivityQC), December 23, 2026 at 0:34 UTC. */
    @Test fun noaaIsReadToADecibel() {
        val raw = listOf(
            -5.0 to 0xB0B6B4, 0.0 to 0x949BB5, 5.0 to 0x6376A8, 10.0 to 0x435E9F, 15.0 to 0x5EADCF, 20.0 to 0x52D6A2, 25.0 to 0x0ED614,
            30.0 to 0x0B880F, 35.0 to 0x095E09, 40.0 to 0xFFE200, 45.0 to 0xFFB100, 50.0 to 0xFF0000, 55.0 to 0xB10000,
        )
        for ((value, color) in raw) assertEquals("$value dBZ", value, dbz(Keys.noaa.read(color or (0xFF shl 24))), 0.6)
    }

    /** The older mosaic puts its radars together differently and draws the same storms a little stronger. */
    @Test fun servicesShowTheSameStorms() {
        val iem = read("iem_dbz", Keys.iem)
        val noaa = read("noaa_dbz", Keys.noaa)
        val both = iem.indices.filter { iem[it].toInt() != 0 && noaa[it].toInt() != 0 }
        assertTrue(both.size > 2500)
        val a = both.map { dbz(iem[it]) }
        val b = both.map { dbz(noaa[it]) }
        assertTrue(a.average() - b.average() in 0.0..8.0)
        val together = a.indices.sumOf { (a[it] - a.average()) * (b[it] - b.average()) } / kotlin.math.sqrt(a.sumOf { (it - a.average()).let { d -> d * d } } * b.sumOf { (it - b.average()).let { d -> d * d } })
        assertTrue("correlation $together", together > 0.7)
    }

    @Test fun stormTops() {
        // From NOAA's raw data (EchoTop_18) at the same minute, in thousands of feet.
        val raw = listOf(7.71 to 0x27D9DC, 9.12 to 0x13EDF1, 11.25 to 0x02008F, 16.08 to 0x0200CD, 19.27 to 0x0200F4, 21.87 to 0x019901, 25.08 to 0x02C102, 28.09 to 0x02E802, 31.35 to 0x939001, 34.86 to 0xBCB901, 42.35 to 0xA40000)
        for ((kft, color) in raw) assertEquals("$kft kft", kft, Scales.topAt(Keys.tops.read(color or (0xFF shl 24)).toInt() and 0xFF), 0.7)
    }

    @Test fun forecastRainAndSnow() {
        val data = read("hrrr_type", Keys.hrrrType)
        val kinds = data.map { it.toInt() and 0xFF }.filter { it != 0 }.map { Scales.kindAt(it) }.toSet()
        assertTrue(Kind.RAIN in kinds)
        val strengths = data.map { it.toInt() and 0xFF }.filter { it != 0 }.map { Scales.typedDbzAt(it) }
        assertTrue(strengths.all { it in -1.0..60.0 })
        // Each ramp starts at 0 dBZ and goes up by 2.5.
        val snow = Legends.HRRR_SNOW.chunked(6).map { (0xFF000000 or it.toLong(16)).toInt() }
        for ((i, color) in snow.withIndex()) {
            val raw = Keys.hrrrType.read(color).toInt() and 0xFF
            assertEquals(Kind.SNOW, Scales.kindAt(raw))
            assertEquals(i * 2.5, Scales.typedDbzAt(raw), 0.8)
        }
    }

    @Test fun worldwideRainAndSnow() {
        val data = read("rainviewer", Keys.rainViewer)
        val noaa = read("noaa_dbz", Keys.noaa)
        val both = data.indices.filter { data[it].toInt() != 0 && noaa[it].toInt() != 0 && dbz(noaa[it]) >= 25 }
        val apart = both.map { abs(dbz(noaa[it]) - Scales.typedDbzAt(data[it].toInt() and 0xFF)) }.sorted()[both.size / 2]
        assertTrue("half are within $apart dBZ, at another minute", apart < 9)
        assertTrue(both.all { Scales.kindAt(data[it].toInt() and 0xFF) == Kind.RAIN })
    }

    /** Colors next to the numbers in the raw data of three stations, in knots. */
    @Test fun windTowardsAndAway() {
        val raw = listOf(
            -92 to 0x2B0399, -79 to 0x2072BD, -65 to 0x52E3E6, -55 to 0x93EAED, -48 to 0x96F1C4, -40 to 0x2DFB33, -30 to 0x04CC04, -20 to 0x029802, -10 to 0x096606, -5 to 0x4A6E3F,
            0 to 0x8A747C, 5 to 0x7D3B43, 10 to 0x6F0304, 20 to 0xA80000, 30 to 0xE30102, 40 to 0xFB5680, 50 to 0xFF9CC8, 58 to 0xFFD8A6, 68 to 0xFFC17D, 77 to 0xFD975B,
        )
        for ((knots, color) in raw) assertEquals("$knots kn", knots.toDouble(), Scales.knotsAt(Keys.velocity.read(color or (0xFF shl 24)).toInt() and 0xFF), 2.0)
        val data = read("velocity", Keys.velocity).map { it.toInt() and 0xFF }.filter { it != 0 }.map { Scales.knotsAt(it) }
        assertTrue(data.size > 3000 && data.any { it < -10 } && data.any { it > 10 } && data.all { it in -110.0..101.0 })
        // The purple of "cannot be told apart from another storm" is no wind.
        assertEquals(0, Keys.velocity.read(0xFFFE00FE.toInt()).toInt())
    }

    /** The type comes with a pixel for eight of the strength each way; its squares would show in the snow line. */
    @Test fun theSnowLineHasNoSteps() {
        val rain = ByteArray(64 * 64) { Scales.dbz(30.0) }
        val types = ByteArray(8 * 8) { i -> if (i % 8 + i / 8 < 8) TypeMap.SNOW else TypeMap.RAIN }
        val merged = TypeMap.merge(rain, 64, 64, types, 8, 8)
        fun snow(x: Int, y: Int) = Scales.kindAt(merged[y * 64 + x].toInt() and 0xFF) == Kind.SNOW
        val line = (0 until 64).map { y -> (0 until 64).count { snow(it, y) }.also { n -> assertTrue("one line in row $y", (0 until n).all { snow(it, y) }) } }
        val middle = line.subList(12, 52)
        assertTrue("$middle", middle.zipWithNext().all { (a, b) -> a - b in 0..3 })
        for ((i, n) in middle.withIndex()) assertEquals("row ${i + 12}", 68.0 - (i + 12), n.toDouble(), 3.0)
        assertTrue("the strength is as it was", merged.all { Scales.typedDbzAt(it.toInt() and 0xFF) == 30.0 })
    }

    @Test fun rainAndSnowAreMergedWithTheStrength() {
        // Four pixels of 20 dBZ; the type picture is half as fine and says snow on the left, nothing on the right.
        val twenty = Scales.dbz(20.0)
        val dbz = ByteArray(8 * 8) { twenty }
        val types = ByteArray(4 * 4) { i -> if (i % 4 == 0) TypeMap.SNOW else 0 }
        val merged = TypeMap.merge(dbz, 8, 8, types, 4, 4)
        assertEquals(Kind.SNOW, Scales.kindAt(merged[0].toInt() and 0xFF))
        // Where nothing is known, the nearest that is known counts.
        assertEquals(Kind.SNOW, Scales.kindAt(merged[7].toInt() and 0xFF))
        assertEquals(20.0, Scales.typedDbzAt(merged[0].toInt() and 0xFF), 0.7)
        val rain = TypeMap.merge(dbz, 8, 8, ByteArray(16), 4, 4)
        assertTrue(rain.all { Scales.kindAt(it.toInt() and 0xFF) == Kind.RAIN })
        assertArrayEquals(ByteArray(64), TypeMap.merge(ByteArray(64), 8, 8, types, 4, 4))
    }

    @Test fun typesOnTheRecordedPicture() {
        val p = picture("noaa_type")
        val data = Keys.noaaType.read(p.argb)
        assertTrue(p.argb.indices.all { (p.argb[it] ushr 24 > 127) == (data[it].toInt() != 0) })
        assertEquals(TypeMap.SNOW, Keys.noaaType.read(0xFFC8C8C8.toInt()))
        assertEquals(TypeMap.RAIN, Keys.noaaType.read(0xFF0450A4.toInt()))
        assertEquals(TypeMap.RAIN, Keys.noaaType.read(0xFFFF3232.toInt()))
    }

    @Test fun damagedPicturesAreNotShown() {
        assertEquals(null, Pixels.decode("<?xml version=\"1.0\"?><ServiceException>".encodeToByteArray()))
        assertEquals(null, Pixels.decode(ByteArray(0)))
    }
}
