package com.l0gic0l.materialradar.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.tan

enum class Polar { NONE, ALWAYS_UP, ALWAYS_DOWN }

data class Span(val start: ZonedDateTime, val end: ZonedDateTime)

/**
 * One day of the sun. The twilight spans run from the morning limit to the evening limit. A golden or blue hour that
 * lasts from morning to evening, as the sun never gets above it, is the morning's; one that lasts through the
 * night, as the sun never gets below it, is the evening's.
 */
data class SunDay(
    val sunrise: ZonedDateTime?,
    val sunset: ZonedDateTime?,
    val noon: ZonedDateTime,
    val dayLength: Duration,
    val civil: Span?,
    val nautical: Span?,
    val astronomical: Span?,
    val goldenMorning: Span?,
    val goldenEvening: Span?,
    val blueMorning: Span?,
    val blueEvening: Span?,
    val polar: Polar,
)

/** Degrees; azimuth is clockwise from north. */
data class SunPosition(val altitude: Double, val azimuth: Double)

/** [phase] runs 0…1 from new moon; [illuminated] is the lit fraction 0…1. */
data class MoonDay(
    val phase: Double,
    val phaseName: String,
    val illuminated: Double,
    val rise: ZonedDateTime?,
    val set: ZonedDateTime?,
    val nextNew: ZonedDateTime,
    val nextFull: ZonedDateTime,
)

/**
 * Sun: the NOAA solar equations (equation of time, declination, hour angle), no ΔT.
 * Moon: Meeus, Astronomical Algorithms 2nd ed., ch. 47 (the largest periodic terms) and the phase times of ch. 49.
 */
object SunMoon {
    const val SUNRISE_ALTITUDE = -0.833
    const val CIVIL_ALTITUDE = -6.0
    const val NAUTICAL_ALTITUDE = -12.0
    const val ASTRONOMICAL_ALTITUDE = -18.0
    const val GOLDEN_TOP = 6.0
    const val GOLDEN_BOTTOM = -4.0
    const val MOON_ALTITUDE = 0.133

    private const val UNIX_EPOCH_JD = 2440587.5
    private const val J2000 = 2451545.0

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun norm360(x: Double) = ((x % 360.0) + 360.0) % 360.0
    private fun sinD(d: Double) = sin(rad(d))
    private fun cosD(d: Double) = cos(rad(d))

    // ---- Time scales ---------------------------------------------------------------------------------

    private fun jd(at: Instant) = at.epochSecond / 86400.0 + at.nano / 86400e9 + UNIX_EPOCH_JD

    private fun instantOf(jd: Double): Instant = Instant.ofEpochMilli(round((jd - UNIX_EPOCH_JD) * 86400e3).toLong())

    private fun centuries(jd: Double) = (jd - J2000) / 36525.0

    /** ΔT = TT − UT in seconds (Espenak and Meeus polynomials). */
    private fun deltaT(jd: Double): Double {
        val y = 2000.0 + (jd - J2000) / 365.25
        return when {
            y in 2005.0..2050.0 -> 62.92 + 0.32217 * (y - 2000) + 0.005589 * (y - 2000).pow(2)
            y in 1986.0..2005.0 -> 63.86 + 0.3345 * (y - 2000) - 0.060374 * (y - 2000).pow(2)
            else -> { val u = (y - 1820) / 100; -20 + 32 * u * u }
        }
    }

    // ---- The sun (NOAA) ------------------------------------------------------------------------------

    private class SunEq(val declination: Double, val eqTime: Double, val apparentLongitude: Double)

    private fun sunEq(jd: Double): SunEq {
        val t = centuries(jd)
        val l0 = norm360(280.46646 + t * (36000.76983 + t * 0.0003032))
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sinD(m) * (1.914602 - t * (0.004817 + 0.000014 * t)) + sinD(2 * m) * (0.019993 - 0.000101 * t) + sinD(3 * m) * 0.000289
        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val apparent = trueLong - 0.00569 - 0.00478 * sinD(omega)
        val meanObliq = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val obliq = meanObliq + 0.00256 * cosD(omega)
        val declination = deg(asin(sinD(obliq) * sinD(apparent)))
        val y = tan(rad(obliq) / 2).pow(2)
        val eqTime = 4.0 * deg(
            y * sinD(2 * l0) - 2 * e * sinD(m) + 4 * e * y * sinD(m) * cosD(2 * l0) -
                0.5 * y * y * sinD(4 * l0) - 1.25 * e * e * sinD(2 * m),
        )
        return SunEq(declination, eqTime, norm360(apparent))
    }

    /** The place where the sun is straight overhead. */
    fun overhead(at: Instant): LatLon {
        val sun = sunEq(jd(at))
        val minutes = (at.epochSecond % 86400) / 60.0
        return LatLon(sun.declination, (180 - (minutes + sun.eqTime) / 4 + 540).mod(360.0) - 180)
    }

    /** cos of the hour angle at which the sun is at [altitude]; beyond ±1 it never gets there. */
    private fun cosHourAngle(altitude: Double, lat: Double, declination: Double): Double {
        val phi = lat.coerceIn(-89.9999, 89.9999)
        return (sinD(altitude) - sinD(phi) * sinD(declination)) / (cosD(phi) * cosD(declination))
    }

    /** Solar noon (JD) of the day whose UTC midnight is [midnight]. */
    private fun noonOf(midnight: Double, lon: Double): Double {
        var noon = midnight + 0.5 - lon / 360.0
        repeat(3) { noon = midnight + (720.0 - 4.0 * lon - sunEq(noon).eqTime) / 1440.0 }
        return noon
    }

    /** The solar noon nearest to local noon of [date], which may fall on the neighbouring UTC date far from Greenwich. */
    private fun solarNoon(date: LocalDate, lon: Double, zone: ZoneId): Pair<Double, Double> {
        val localNoon = jd(date.atTime(12, 0).atZone(zone).toInstant())
        val base = floor(localNoon - 0.5) + 0.5
        var best = 0.0
        var bestMidnight = base
        var bestGap = Double.MAX_VALUE
        for (k in -1..1) {
            val midnight = base + k
            val noon = noonOf(midnight, lon)
            if (abs(noon - localNoon) < bestGap) { bestGap = abs(noon - localNoon); best = noon; bestMidnight = midnight }
        }
        return best to bestMidnight
    }

    /** When the sun crosses [altitude] on the way up or down around [noon], or null when it never does. */
    private fun crossing(noon: Double, midnight: Double, altitude: Double, rising: Boolean, lat: Double, lon: Double): Double? {
        val first = cosHourAngle(altitude, lat, sunEq(noon).declination)
        if (first > 1.0 || first < -1.0) return null
        var t = noon
        repeat(4) {
            val eq = sunEq(t)
            val h = deg(acos(cosHourAngle(altitude, lat, eq.declination).coerceIn(-1.0, 1.0)))
            val n = midnight + (720.0 - 4.0 * lon - eq.eqTime) / 1440.0
            t = if (rising) n - h / 360.0 else n + h / 360.0
        }
        return t
    }

    fun sunDay(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): SunDay {
        val (noon, midnight) = solarNoon(date, lon, zone)
        fun zdt(jd: Double?) = jd?.let { ZonedDateTime.ofInstant(instantOf(it), zone) }
        fun at(altitude: Double, rising: Boolean) = zdt(crossing(noon, midnight, altitude, rising, lat, lon))
        fun span(from: ZonedDateTime?, to: ZonedDateTime?) = if (from != null && to != null) Span(from, to) else null

        /** When the sun is between two altitudes, in the morning and in the evening. */
        fun between(low: Double, high: Double): Pair<Span?, Span?> {
            val lowUp = at(low, true)
            val highUp = at(high, true)
            val highDown = at(high, false)
            val declination = sunEq(noon).declination
            return when {
                lowUp != null && highUp != null -> Span(lowUp, highUp) to span(highDown, at(low, false))
                lowUp != null -> span(lowUp, at(low, false)) to null
                highUp != null -> null to span(highDown, zdt(crossing(noon + 1, midnight + 1, high, true, lat, lon)))
                cosHourAngle(low, lat, declination) < -1 && cosHourAngle(high, lat, declination) > 1 -> span(zdt(noon - 0.5), zdt(noon + 0.5)) to null
                else -> null to null
            }
        }

        val golden = between(GOLDEN_BOTTOM, GOLDEN_TOP)
        val blue = between(CIVIL_ALTITUDE, GOLDEN_BOTTOM)
        val sunrise = at(SUNRISE_ALTITUDE, true)
        val sunset = at(SUNRISE_ALTITUDE, false)
        val cosH = cosHourAngle(SUNRISE_ALTITUDE, lat, sunEq(noon).declination)
        val polar = when {
            sunrise != null && sunset != null -> Polar.NONE
            cosH < -1.0 -> Polar.ALWAYS_UP
            else -> Polar.ALWAYS_DOWN
        }
        val length = when (polar) {
            Polar.NONE -> Duration.between(sunrise!!, sunset!!)
            Polar.ALWAYS_UP -> Duration.ofHours(24)
            Polar.ALWAYS_DOWN -> Duration.ZERO
        }
        return SunDay(
            sunrise = sunrise,
            sunset = sunset,
            noon = zdt(noon)!!,
            dayLength = length,
            civil = span(at(CIVIL_ALTITUDE, true), at(CIVIL_ALTITUDE, false)),
            nautical = span(at(NAUTICAL_ALTITUDE, true), at(NAUTICAL_ALTITUDE, false)),
            astronomical = span(at(ASTRONOMICAL_ALTITUDE, true), at(ASTRONOMICAL_ALTITUDE, false)),
            goldenMorning = golden.first,
            goldenEvening = golden.second,
            blueMorning = blue.first,
            blueEvening = blue.second,
            polar = polar,
        )
    }

    /** The sun's altitude (no refraction) and azimuth for an observer at [lat], [lon] (east positive). */
    fun sunPosition(at: Instant, lat: Double, lon: Double): SunPosition {
        val jd = jd(at)
        val eq = sunEq(jd)
        val minutesUtc = ((jd + 0.5) % 1.0) * 1440.0
        val trueSolarTime = (minutesUtc + eq.eqTime + 4.0 * lon) % 1440.0
        var hourAngle = trueSolarTime / 4.0 - 180.0
        if (hourAngle < -180) hourAngle += 360.0
        val phi = lat.coerceIn(-89.9999, 89.9999)
        val cosZenith = (sinD(phi) * sinD(eq.declination) + cosD(phi) * cosD(eq.declination) * cosD(hourAngle)).coerceIn(-1.0, 1.0)
        val zenith = deg(acos(cosZenith))
        val sinZ = sinD(zenith)
        var azimuth = 180.0
        if (sinZ > 1e-9) {
            val a = deg(acos(((sinD(phi) * cosZenith - sinD(eq.declination)) / (cosD(phi) * sinZ)).coerceIn(-1.0, 1.0)))
            azimuth = if (hourAngle > 0) norm360(a + 180.0) else norm360(540.0 - a)
        }
        return SunPosition(90.0 - zenith, azimuth)
    }

    /** The sun's altitude at [steps] + 1 moments, from the midnight that begins [date] to the one that ends it. */
    fun sunPath(date: LocalDate, lat: Double, lon: Double, zone: ZoneId, steps: Int): FloatArray {
        val start = date.atStartOfDay(zone).toInstant()
        val length = Duration.between(start, date.plusDays(1).atStartOfDay(zone).toInstant()).toMillis()
        return FloatArray(steps + 1) { sunPosition(start.plusMillis(length * it / steps), lat, lon).altitude.toFloat() }
    }

    // ---- The moon (Meeus ch. 47, main terms) ---------------------------------------------------------

    /** Table 47.A: D, M, M', F, Σl (1e-6 degree), Σr (1e-3 km). */
    private val longitudeTerms = arrayOf(
        intArrayOf(0, 0, 1, 0, 6288774, -20905355),
        intArrayOf(2, 0, -1, 0, 1274027, -3699111),
        intArrayOf(2, 0, 0, 0, 658314, -2955968),
        intArrayOf(0, 0, 2, 0, 213618, -569925),
        intArrayOf(0, 1, 0, 0, -185116, 48888),
        intArrayOf(0, 0, 0, 2, -114332, -3149),
        intArrayOf(2, 0, -2, 0, 58793, 246158),
        intArrayOf(2, -1, -1, 0, 57066, -152138),
        intArrayOf(2, 0, 1, 0, 53322, -170733),
        intArrayOf(2, -1, 0, 0, 45758, -204586),
        intArrayOf(0, 1, -1, 0, -40923, -129620),
        intArrayOf(1, 0, 0, 0, -34720, 108743),
        intArrayOf(0, 1, 1, 0, -30383, 104755),
        intArrayOf(2, 0, 0, -2, 15327, 10321),
        intArrayOf(0, 0, 1, 2, -12528, 0),
        intArrayOf(0, 0, 1, -2, 10980, 79661),
        intArrayOf(4, 0, -1, 0, 10675, -34782),
        intArrayOf(0, 0, 3, 0, 10034, -23210),
        intArrayOf(4, 0, -2, 0, 8548, -21636),
        intArrayOf(2, 1, -1, 0, -7888, 24208),
        intArrayOf(2, 1, 0, 0, -6766, 30824),
        intArrayOf(1, 0, -1, 0, -5163, -8379),
        intArrayOf(1, 1, 0, 0, 4987, -16675),
        intArrayOf(2, -1, 1, 0, 4036, -12831),
        intArrayOf(2, 0, 2, 0, 3994, -10445),
        intArrayOf(4, 0, 0, 0, 3861, -11650),
        intArrayOf(2, 0, -3, 0, 3665, 14403),
        intArrayOf(0, 1, -2, 0, -2689, -7003),
        intArrayOf(2, 0, -1, 2, -2602, 0),
        intArrayOf(2, -1, -2, 0, 2390, 10056),
        intArrayOf(1, 0, 1, 0, -2348, 6322),
        intArrayOf(2, -2, 0, 0, 2236, -9884),
    )

    /** Table 47.B: D, M, M', F, Σb (1e-6 degree). */
    private val latitudeTerms = arrayOf(
        intArrayOf(0, 0, 0, 1, 5128122),
        intArrayOf(0, 0, 1, 1, 280602),
        intArrayOf(0, 0, 1, -1, 277693),
        intArrayOf(2, 0, 0, -1, 173237),
        intArrayOf(2, 0, -1, 1, 55413),
        intArrayOf(2, 0, -1, -1, 46271),
        intArrayOf(2, 0, 0, 1, 32573),
        intArrayOf(0, 0, 2, 1, 17198),
        intArrayOf(2, 0, 1, -1, 9266),
        intArrayOf(0, 0, 2, -1, 8822),
        intArrayOf(2, -1, 0, -1, 8216),
        intArrayOf(2, 0, -2, -1, 4324),
        intArrayOf(2, 0, 1, 1, 4200),
        intArrayOf(2, 1, 0, -1, -3359),
        intArrayOf(2, -1, -1, 1, 2463),
        intArrayOf(2, -1, 0, 1, 2211),
        intArrayOf(2, -1, -1, -1, 2065),
        intArrayOf(0, 1, -1, -1, -1870),
        intArrayOf(4, 0, -1, -1, 1828),
        intArrayOf(0, 1, 0, 1, -1794),
        intArrayOf(0, 0, 0, 3, -1749),
        intArrayOf(0, 1, -1, 1, -1565),
        intArrayOf(1, 0, 0, 1, -1491),
        intArrayOf(0, 1, 1, 1, -1475),
        intArrayOf(0, 1, 1, -1, -1410),
        intArrayOf(0, 1, 0, -1, -1344),
        intArrayOf(1, 0, 0, -1, -1335),
        intArrayOf(0, 0, 3, 1, 1107),
        intArrayOf(4, 0, 0, -1, 1021),
        intArrayOf(4, 0, -1, 1, 833),
    )

    private class MoonEcl(val longitude: Double, val latitude: Double, val distanceKm: Double, val obliquity: Double)

    /** Apparent geocentric ecliptic position of the moon at dynamical time [jde]. */
    private fun moonEcliptic(jde: Double): MoonEcl {
        val t = centuries(jde)
        val lp = norm360(218.3164477 + 481267.88123421 * t - 0.0015786 * t * t + t * t * t / 538841.0 - t * t * t * t / 65194000.0)
        val d = norm360(297.8501921 + 445267.1114034 * t - 0.0018819 * t * t + t * t * t / 545868.0 - t * t * t * t / 113065000.0)
        val m = norm360(357.5291092 + 35999.0502909 * t - 0.0001536 * t * t + t * t * t / 24490000.0)
        val mp = norm360(134.9633964 + 477198.8675055 * t + 0.0087414 * t * t + t * t * t / 69699.0 - t * t * t * t / 14712000.0)
        val f = norm360(93.2720950 + 483202.0175233 * t - 0.0036539 * t * t - t * t * t / 3526000.0 + t * t * t * t / 863310000.0)
        val a1 = norm360(119.75 + 131.849 * t)
        val a2 = norm360(53.09 + 479264.290 * t)
        val a3 = norm360(313.45 + 481266.484 * t)
        val e = 1.0 - 0.002516 * t - 0.0000074 * t * t

        var sl = 0.0
        var sr = 0.0
        for (r in longitudeTerms) {
            val arg = r[0] * d + r[1] * m + r[2] * mp + r[3] * f
            val w = when (abs(r[1])) { 1 -> e; 2 -> e * e; else -> 1.0 }
            sl += r[4] * w * sinD(arg)
            sr += r[5] * w * cosD(arg)
        }
        var sb = 0.0
        for (r in latitudeTerms) {
            val arg = r[0] * d + r[1] * m + r[2] * mp + r[3] * f
            val w = when (abs(r[1])) { 1 -> e; 2 -> e * e; else -> 1.0 }
            sb += r[4] * w * sinD(arg)
        }
        sl += 3958 * sinD(a1) + 1962 * sinD(lp - f) + 318 * sinD(a2)
        sb += -2235 * sinD(lp) + 382 * sinD(a3) + 175 * sinD(a1 - f) + 175 * sinD(a1 + f) + 127 * sinD(lp - mp) - 115 * sinD(lp + mp)

        // Nutation in longitude and obliquity (low precision, arc seconds), then the true obliquity.
        val omega = 125.04452 - 1934.136261 * t
        val ls = 280.4665 + 36000.7698 * t
        val dPsi = (-17.20 * sinD(omega) - 1.32 * sinD(2 * ls) - 0.23 * sinD(2 * lp) + 0.21 * sinD(2 * omega)) / 3600.0
        val dEps = (9.20 * cosD(omega) + 0.57 * cosD(2 * ls) + 0.10 * cosD(2 * lp) - 0.09 * cosD(2 * omega)) / 3600.0
        val eps0 = 23.439291 - 0.0130042 * t
        return MoonEcl(norm360(lp + sl / 1e6 + dPsi), sb / 1e6, 385000.56 + sr / 1000.0, eps0 + dEps)
    }

    private fun moonEclipticAt(jd: Double) = moonEcliptic(jd + deltaT(jd) / 86400.0)

    /** The moon's geocentric altitude (degrees) above the true horizon, without refraction or parallax. */
    private fun moonAltitude(jd: Double, lat: Double, lon: Double): Double {
        val ecl = moonEclipticAt(jd)
        val lam = ecl.longitude
        val ra = deg(atan2(sinD(lam) * cosD(ecl.obliquity) - tan(rad(ecl.latitude)) * sinD(ecl.obliquity), cosD(lam)))
        val dec = deg(asin((sinD(ecl.latitude) * cosD(ecl.obliquity) + cosD(ecl.latitude) * sinD(ecl.obliquity) * sinD(lam)).coerceIn(-1.0, 1.0)))
        val t = centuries(jd)
        val gmst = 280.46061837 + 360.98564736629 * (jd - J2000) + 0.000387933 * t * t - t * t * t / 38710000.0
        val hourAngle = gmst + lon - ra
        return deg(asin((sinD(lat) * sinD(dec) + cosD(lat) * cosD(dec) * cosD(hourAngle)).coerceIn(-1.0, 1.0)))
    }

    /** Moon rise and set within [from, to): hourly samples of the altitude, a parabola through three of them, then a secant polish. */
    private fun moonEvents(from: Instant, to: Instant, lat: Double, lon: Double): Pair<Instant?, Instant?> {
        val start = jd(from)
        val end = jd(to)
        val step = 1.0 / 24.0
        val times = ArrayList<Double>()
        var t = start
        while (t < end) { times += t; t += step }
        times += end
        val h = times.map { moonAltitude(it, lat, lon) - MOON_ALTITUDE }
        var rise: Double? = null
        var set: Double? = null
        for (i in 0 until times.size - 1) {
            if ((h[i] < 0) == (h[i + 1] < 0)) continue
            val t0 = times[i]
            val t1 = times[i + 1]
            // Parabola through the neighbours gives the first estimate.
            val a = h[maxOf(i - 1, 0)]
            val b = h[i]
            val c = h[i + 1]
            val dd = if (i + 2 < h.size) h[i + 2] else c
            val estimate = parabolaRoot(if (i >= 1) a else b - (c - b), b, c, dd, t0, t1)
            val refined = secant(estimate.coerceIn(t0, t1), t0, t1) { moonAltitude(it, lat, lon) - MOON_ALTITUDE }
            val eventTime = refined ?: continue
            if (h[i] < 0) { if (rise == null) rise = eventTime } else { if (set == null) set = eventTime }
        }
        return rise?.let { instantOf(it) } to set?.let { instantOf(it) }
    }

    /** Root in [t0, t1] of the quadratic through the samples at t0-step, t0, t1, t1+step, using the middle pair's fit. */
    private fun parabolaRoot(hPrev: Double, h0: Double, h1: Double, hNext: Double, t0: Double, t1: Double): Double {
        // Second difference from the four samples, then solve h0 + s*(h1-h0) + s(s-1)/2 * curvature = 0.
        val curvature = ((h1 - 2 * h0 + hPrev) + (hNext - 2 * h1 + h0)) / 2.0
        var s = if (h1 != h0) -h0 / (h1 - h0) else 0.5
        repeat(5) {
            val f = h0 + s * (h1 - h0) + s * (s - 1) / 2.0 * curvature
            val df = (h1 - h0) + (s - 0.5) * curvature
            if (abs(df) > 1e-12) s -= f / df
        }
        return t0 + s.coerceIn(0.0, 1.0) * (t1 - t0)
    }

    private fun secant(guess: Double, lo: Double, hi: Double, f: (Double) -> Double): Double? {
        var x0 = guess
        var x1 = (guess + 1.0 / 1440.0).coerceIn(lo, hi)
        if (x1 == x0) x1 = (guess - 1.0 / 1440.0).coerceIn(lo, hi)
        var f0 = f(x0)
        var f1 = f(x1)
        repeat(8) {
            if (abs(f1 - f0) < 1e-12) return x1.takeIf { abs(f1) < 0.05 }
            val x2 = (x1 - f1 * (x1 - x0) / (f1 - f0)).coerceIn(lo - 1.0 / 24, hi + 1.0 / 24)
            x0 = x1; f0 = f1; x1 = x2; f1 = f(x1)
            if (abs(x1 - x0) < 1e-7) return x1
        }
        return x1.takeIf { abs(f1) < 0.01 }
    }

    // ---- Phases (Meeus ch. 49) -----------------------------------------------------------------------

    /** The instant (UT) of the new moon for integer [k], or of the full moon for k + 0.5. */
    internal fun phaseInstant(k: Double): Instant {
        val t = k / 1236.85
        var jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t * t - 0.000000150 * t * t * t + 0.00000000073 * t * t * t * t
        val e = 1 - 0.002516 * t - 0.0000074 * t * t
        val m = norm360(2.5534 + 29.10535670 * k - 0.0000014 * t * t - 0.00000011 * t * t * t)
        val mp = norm360(201.5643 + 385.81693528 * k + 0.0107582 * t * t + 0.00001238 * t * t * t - 0.000000058 * t * t * t * t)
        val f = norm360(160.7108 + 390.67050284 * k - 0.0016118 * t * t - 0.00000227 * t * t * t + 0.000000011 * t * t * t * t)
        val om = norm360(124.7746 - 1.56375588 * k + 0.0020672 * t * t + 0.00000215 * t * t * t)
        val full = abs(k - round(k)) > 0.25
        val corr = if (!full) {
            -0.40720 * sinD(mp) + 0.17241 * e * sinD(m) + 0.01608 * sinD(2 * mp) + 0.01039 * sinD(2 * f) +
                0.00739 * e * sinD(mp - m) - 0.00514 * e * sinD(mp + m) + 0.00208 * e * e * sinD(2 * m)
        } else {
            -0.40614 * sinD(mp) + 0.17302 * e * sinD(m) + 0.01614 * sinD(2 * mp) + 0.01043 * sinD(2 * f) +
                0.00734 * e * sinD(mp - m) - 0.00515 * e * sinD(mp + m) + 0.00209 * e * e * sinD(2 * m)
        }
        // The remaining terms are the same for new and full moon.
        val common = -0.00111 * sinD(mp - 2 * f) - 0.00057 * sinD(mp + 2 * f) + 0.00056 * e * sinD(2 * mp + m) -
            0.00042 * sinD(3 * mp) + 0.00042 * e * sinD(m + 2 * f) + 0.00038 * e * sinD(m - 2 * f) -
            0.00024 * e * sinD(2 * mp - m) - 0.00017 * sinD(om) - 0.00007 * sinD(mp + 2 * m) +
            0.00004 * sinD(2 * mp - 2 * f) + 0.00004 * sinD(3 * m) + 0.00003 * sinD(mp + m - 2 * f) +
            0.00003 * sinD(2 * mp + 2 * f) - 0.00003 * sinD(mp + m + 2 * f) + 0.00003 * sinD(mp - m + 2 * f) -
            0.00002 * sinD(mp - m - 2 * f) - 0.00002 * sinD(3 * mp + m) + 0.00002 * sinD(4 * mp)
        val a = doubleArrayOf(
            299.77 + 0.107408 * k - 0.009173 * t * t, 251.88 + 0.016321 * k, 251.83 + 26.651886 * k,
            349.42 + 36.412478 * k, 84.66 + 18.206239 * k, 141.74 + 53.303771 * k, 207.14 + 2.453732 * k,
            154.84 + 7.306860 * k, 34.52 + 27.261239 * k, 207.19 + 0.121824 * k, 291.34 + 1.844379 * k,
            161.72 + 24.198154 * k, 239.56 + 25.513099 * k, 331.55 + 3.592518 * k,
        )
        val w = doubleArrayOf(0.000325, 0.000165, 0.000164, 0.000126, 0.000110, 0.000062, 0.000060, 0.000056, 0.000047, 0.000042, 0.000040, 0.000037, 0.000035, 0.000023)
        var planetary = 0.0
        for (i in a.indices) planetary += w[i] * sinD(a[i])
        jde += corr + common + planetary
        return instantOf(jde - deltaT(jde) / 86400.0)
    }

    private fun nextPhase(from: Instant, full: Boolean, zone: ZoneId): ZonedDateTime {
        val yearFraction = 2000.0 + (jd(from) - J2000) / 365.25
        var k = floor((yearFraction - 2000.0) * 12.3685) - 1.0 + if (full) 0.5 else 0.0
        while (true) {
            val at = phaseInstant(k)
            if (!at.isBefore(from)) return ZonedDateTime.ofInstant(at, zone)
            k += 1.0
        }
    }

    private val phaseNames = listOf(
        "New moon", "Waxing crescent", "First quarter", "Waxing gibbous",
        "Full moon", "Waning gibbous", "Last quarter", "Waning crescent",
    )

    /** How many degrees the moon is ahead of the sun. */
    private fun elongationAt(at: Instant) = jd(at).let { norm360(moonEclipticAt(it).longitude - sunEq(it).apparentLongitude) }

    /** The phase at [at], 0…1 from new moon to new moon. */
    fun moonPhase(at: Instant): Double = elongationAt(at) / 360.0

    fun moonDay(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): MoonDay {
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        val noon = jd(date.atTime(12, 0).atZone(zone).toInstant())
        val moon = moonEclipticAt(noon)
        val sunLongitude = sunEq(noon).apparentLongitude
        val elongation = norm360(moon.longitude - sunLongitude)
        val phase = elongation / 360.0
        val psi = deg(acos((cosD(moon.latitude) * cosD(elongation)).coerceIn(-1.0, 1.0)))
        val illuminated = (1 - cosD(psi)) / 2
        // A principal phase names the local day on which its exact moment falls; other days take the
        // in-between name, so the day before last quarter reads "Waning gibbous", not "Last quarter".
        val e0 = elongationAt(start)
        val span = norm360(elongationAt(end) - e0)
        val principal = (0..3).firstOrNull { norm360(it * 90.0 - e0) < span }
        val name = if (principal != null) phaseNames[principal * 2] else phaseNames[(elongation / 90.0).toInt() * 2 + 1]
        val (rise, set) = moonEvents(start, end, lat, lon)
        fun zdt(i: Instant?) = i?.let { ZonedDateTime.ofInstant(it, zone) }
        return MoonDay(phase, name, illuminated, zdt(rise), zdt(set), nextPhase(start, false, zone), nextPhase(start, true, zone))
    }
}
