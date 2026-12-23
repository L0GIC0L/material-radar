package com.l0gic0l.materialradar.core

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Everything is kept in the units weather services measure in: °C, m/s, hPa, mm (snow in cm) and
 * meters. These turn it into what the person reads.
 */

enum class TempUnit(val label: String) {
    F("°F"), C("°C");

    fun of(celsius: Double): Double = if (this == F) celsius * 9 / 5 + 32 else celsius
}

enum class SpeedUnit(val label: String, private val perMs: Double) {
    MPH("mph", 2.236936), KMH("km/h", 3.6), MS("m/s", 1.0), KNOTS("kn", 1.943844), BEAUFORT("Bft", 0.0);

    fun of(ms: Double): Double = if (this == BEAUFORT) (ms / 0.836).pow(2.0 / 3).roundToInt().coerceAtMost(12).toDouble() else ms * perMs
}

enum class PressureUnit(val label: String, private val perHpa: Double) {
    INHG("inHg", 0.0295299831), HPA("hPa", 1.0), MMHG("mmHg", 0.750061576);

    fun of(hpa: Double): Double = hpa * perHpa
}

enum class RainUnit(val label: String, val snowLabel: String) {
    INCH("in", "in"), MM("mm", "cm");

    fun of(mm: Double): Double = if (this == INCH) mm / 25.4 else mm
    fun ofSnow(cm: Double): Double = if (this == INCH) cm / 2.54 else cm
}

enum class DistanceUnit(val label: String) {
    MILES("mi"), KM("km");

    fun of(meters: Double): Double = if (this == MILES) meters / 1609.344 else meters / 1000
}

data class Units(
    val temp: TempUnit,
    val speed: SpeedUnit,
    val pressure: PressureUnit,
    val rain: RainUnit,
    val distance: DistanceUnit,
    /** 24-hour clock. */
    val h24: Boolean,
) {
    fun temp(celsius: Double): String = "${whole(temp.of(celsius))}°"

    /** A difference between two temperatures. */
    fun degrees(celsius: Double): Double = if (temp == TempUnit.F) celsius * 9 / 5 else celsius

    fun speed(ms: Double): String = "${speed.of(ms).roundToInt()} ${speed.label}"

    fun pressure(hpa: Double): String = "${pressureNumber(hpa)} ${pressure.label}"

    fun pressureNumber(hpa: Double): String = pressure.of(hpa).let { if (pressure == PressureUnit.INHG) "%.2f".format(Locale.US, it) else "${it.roundToInt()}" }

    fun rain(mm: Double): String = "${rainNumber(mm)} ${rain.label}"

    fun rainNumber(mm: Double): String = rain.of(mm).let { if (rain == RainUnit.INCH) small(it, 2, 0.01) else small(it, 1, 0.1) }

    fun snow(cm: Double): String = rain.ofSnow(cm).let { "${small(it, if (rain == RainUnit.MM && it >= 3) 0 else 1, 0.1)} ${rain.snowLabel}" }

    fun distance(meters: Double): String {
        val d = distance.of(meters)
        return when {
            d >= 3 -> "${d.roundToInt()} ${distance.label}"
            distance == DistanceUnit.KM && d < 1 -> (if (meters >= 100) 100 else 10).let { step -> "${(meters / step).roundToInt() * step} m" }
            else -> "${trimmed("%.1f".format(Locale.US, d))} ${distance.label}"
        }
    }

    fun time(t: ZonedDateTime): String = t.format(if (h24) TIME_24 else TIME_12)

    fun hour(t: ZonedDateTime): String = t.format(if (h24) HOUR_24 else HOUR_12)

    companion object {
        private val TIME_12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        private val TIME_24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
        private val HOUR_12 = DateTimeFormatter.ofPattern("h a", Locale.US)
        private val HOUR_24 = DateTimeFormatter.ofPattern("HH", Locale.US)

        /** Countries, and what they use instead of Celsius, kilometers and millimeters. */
        private val FAHRENHEIT = setOf("US", "BS", "BZ", "KY", "PW", "FM", "MH", "LR", "PR", "GU", "VI", "AS", "MP")

        fun forLocale(locale: Locale, h24: Boolean): Units = when (locale.country) {
            in FAHRENHEIT -> Units(TempUnit.F, SpeedUnit.MPH, PressureUnit.INHG, RainUnit.INCH, DistanceUnit.MILES, h24)
            "GB" -> Units(TempUnit.C, SpeedUnit.MPH, PressureUnit.HPA, RainUnit.MM, DistanceUnit.MILES, h24)
            else -> Units(TempUnit.C, SpeedUnit.KMH, PressureUnit.HPA, RainUnit.MM, DistanceUnit.KM, h24)
        }
    }
}

/** A whole number with a real minus sign, and never "−0". */
fun whole(x: Double): String = x.roundToInt().let { if (it < 0) "−${-it}" else "$it" }

private fun trimmed(number: String): String = if ('.' in number) number.trimEnd('0').trimEnd('.') else number

/** An amount with up to [digits] decimals; one below [least] is shown as less than that, not as nothing. */
private fun small(x: Double, digits: Int, least: Double): String = when {
    abs(x) < 1e-9 -> "0"
    x < least / 2 -> "<$least"
    x >= 10 -> "${x.roundToInt()}"
    else -> trimmed("%.${digits}f".format(Locale.US, x))
}
