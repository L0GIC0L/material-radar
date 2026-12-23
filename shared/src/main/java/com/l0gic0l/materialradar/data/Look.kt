package com.l0gic0l.materialradar.data

/*
 * The choices behind the Look and Motion pages of Settings. Each has a label for its button and,
 * where it scales something, the factor.
 */

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How colorful the theme is. It works on the accent colors and on wallpaper colors alike. */
enum class PaletteStyle(val label: String) { SOFT("Soft"), VIBRANT("Vibrant"), PLAYFUL("Playful"), MONO("Mono") }

/** How far text and outlines stand out from what is behind them. */
enum class Contrast(val label: String, val amount: Float) { NORMAL("Normal", 0f), MEDIUM("Medium", 0.5f), HIGH("High", 1f) }

/** Rounding of cards, tiles and buttons relative to the default. */
enum class Corners(val label: String, val factor: Float) { SHARP("Sharp", 0.25f), SOFT("Soft", 0.6f), ROUND("Round", 1f), EXTRA("Extra", 1.35f) }

/** Outline of the badges behind icons. */
enum class IconShape(val label: String) { MIXED("Mixed"), COOKIE("Cookie"), CIRCLE("Circle"), SQUARE("Square") }

/** Weight of the large temperature. */
enum class NumberStyle(val label: String, val weight: Int) { LIGHT("Light", 300), MEDIUM("Medium", 500), HEAVY("Heavy", 800) }

/** How the weather symbols are drawn. */
enum class IconStyle(val label: String) { COLORFUL("Colorful"), THEME("Theme"), LINE("Line") }

/** Material's two motion schemes: one overshoots and settles, the other glides to a stop. */
enum class MotionStyle(val label: String) { BOUNCY("Bouncy"), SMOOTH("Smooth") }

/** Length of every animation relative to the default. */
enum class MotionSpeed(val label: String, val factor: Float) { SLOW("Slow", 1.7f), NORMAL("Normal", 1f), FAST("Fast", 0.6f) }

/** How a screen opens. */
enum class ScreenTransition(val label: String) { GROW("Grow"), SLIDE("Slide"), RISE("Rise"), FADE("Fade") }

/** How new numbers and cards arrive. */
enum class Arrival(val label: String) { POP("Pop"), RISE("Rise"), FLIP("Flip"), WIPE("Wipe"), NONE("None") }

/** What moves behind the cards. */
enum class Backdrop(val label: String) { GLOW("Glow"), SHAPES("Shapes"), WAVES("Waves"), SPARKS("Sparks"), NONE("None") }

/** How much goes on in the sky above the forecast. */
enum class SkyMotion(val label: String) { FULL("Full"), CALM("Calm"), STILL("Still") }

/** Strength of the vibration under a finger. */
enum class HapticStrength(val label: String) { OFF("Off"), LIGHT("Light"), MEDIUM("Medium"), STRONG("Strong") }

/** Which way up the app may turn. */
enum class ScreenLock(val label: String) { AUTO("Auto"), PORTRAIT("Portrait"), LANDSCAPE("Landscape") }

/**
 * Theme color when wallpaper colors are off: the default blue palette turned round the color wheel.
 * [CUSTOM] turns it by [UiPrefs.customHue] instead.
 */
enum class AccentColor(val label: String, val hueShift: Float) {
    BLUE("Blue", 0f), TEAL("Teal", -48f), GREEN("Green", -92f), ORANGE("Orange", 168f), ROSE("Rose", 118f), PURPLE("Purple", 50f),
    CYAN("Cyan", -28f), LIME("Lime", -130f), AMBER("Amber", -176f), RED("Red", 138f), PINK("Pink", 92f), CUSTOM("Custom", 0f),
}
