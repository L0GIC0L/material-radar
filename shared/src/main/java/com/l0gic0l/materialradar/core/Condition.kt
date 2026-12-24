package com.l0gic0l.materialradar.core

/** What the sky does, as far as a picture of it is concerned. */
enum class Sky { CLEAR, MOSTLY_CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, FREEZING_RAIN, SNOW, THUNDER }

/** The weather at a time: its kind, its [strength] from 1 to 3, and whether it comes in showers or with hail. */
data class Condition(val sky: Sky, val strength: Int = 2, val showers: Boolean = false, val hail: Boolean = false) {
    val wet get() = sky.ordinal >= Sky.DRIZZLE.ordinal
    val frozen get() = sky == Sky.SNOW || sky == Sky.FREEZING_RAIN

    fun label(day: Boolean): String {
        val how = when (strength) { 1 -> "Light "; 3 -> "Heavy "; else -> "" }
        return when (sky) {
            Sky.CLEAR -> if (day) "Sunny" else "Clear"
            Sky.MOSTLY_CLEAR -> if (day) "Mostly sunny" else "Mostly clear"
            Sky.PARTLY_CLOUDY -> "Partly cloudy"
            Sky.CLOUDY -> "Cloudy"
            Sky.FOG -> "Fog"
            Sky.DRIZZLE -> how + "drizzle"
            Sky.RAIN -> how + if (showers) "showers" else "rain"
            Sky.FREEZING_RAIN -> how + "freezing rain"
            Sky.SNOW -> how + if (showers) "snow showers" else "snow"
            Sky.THUNDER -> if (hail) "Thunderstorms with hail" else "Thunderstorms"
        }.replaceFirstChar(Char::uppercase)
    }

    companion object {
        /** From a WMO weather code as Open-Meteo uses them; one it does not know counts as cloudy. */
        fun of(code: Int): Condition = when (code) {
            0 -> Condition(Sky.CLEAR)
            1 -> Condition(Sky.MOSTLY_CLEAR)
            2 -> Condition(Sky.PARTLY_CLOUDY)
            3 -> Condition(Sky.CLOUDY)
            45, 48 -> Condition(Sky.FOG)
            51 -> Condition(Sky.DRIZZLE, 1)
            53 -> Condition(Sky.DRIZZLE, 2)
            55 -> Condition(Sky.DRIZZLE, 3)
            56 -> Condition(Sky.FREEZING_RAIN, 1)
            57, 66 -> Condition(Sky.FREEZING_RAIN, 2)
            67 -> Condition(Sky.FREEZING_RAIN, 3)
            61 -> Condition(Sky.RAIN, 1)
            63 -> Condition(Sky.RAIN, 2)
            65 -> Condition(Sky.RAIN, 3)
            80 -> Condition(Sky.RAIN, 1, showers = true)
            81 -> Condition(Sky.RAIN, 2, showers = true)
            82 -> Condition(Sky.RAIN, 3, showers = true)
            71, 77 -> Condition(Sky.SNOW, 1)
            73 -> Condition(Sky.SNOW, 2)
            75 -> Condition(Sky.SNOW, 3)
            85 -> Condition(Sky.SNOW, 1, showers = true)
            86 -> Condition(Sky.SNOW, 2, showers = true)
            95 -> Condition(Sky.THUNDER)
            96, 99 -> Condition(Sky.THUNDER, 3, hail = true)
            else -> Condition(Sky.CLOUDY)
        }
    }
}
