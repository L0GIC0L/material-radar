package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.SpeedUnit
import com.l0gic0l.materialradar.core.TempUnit
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    @Test fun survivesSavingAndLoading() {
        val p = UiPrefs(theme = ThemeMode.DARK, hiddenCards = setOf(CardId.MODELS), temp = TempUnit.C, radar = RadarPrefs(overlays = setOf(Overlay.CELLS, Overlay.WIND)))
        assertEquals(p, StateJson.decodeFromString(UiPrefs.serializer(), StateJson.encodeToString(UiPrefs.serializer(), p)))
        assertEquals("{}", StateJson.encodeToString(UiPrefs.serializer(), UiPrefs()))
    }

    /** A backup from a newer version may hold choices this one has never heard of. */
    /** After an update everything is as it was. Version 1.1.0 itself has written these files, with every choice it had. */
    @Test fun understandsWhatOlderVersionsStored() {
        val states = javaClass.getResource("/states-1.1.0.txt")!!.readText().trim().lines()
        assertEquals(11, states.size)
        for (state in states) assertEquals(StateJson.parseToJsonElement(state), StateJson.encodeToJsonElement(AppState.serializer(), StateJson.decodeFromString(AppState.serializer(), state)))
    }

    @Test fun unknownChoicesFallBack() {
        val p = StateJson.decodeFromString(UiPrefs.serializer(), """{"theme":"NEON","pureBlack":true,"something":1,"radar":{"product":"ANTIMATTER","opacity":50}}""")
        assertEquals(ThemeMode.SYSTEM, p.theme)
        assertTrue(p.pureBlack)
        assertEquals(Product.TYPE, p.radar.product)
        assertEquals(50, p.radar.opacity)
    }

    @Test fun cardsAddedByAnUpdateAppear() {
        val p = UiPrefs(cards = listOf(CardId.DAILY, CardId.RAIN), hiddenCards = setOf(CardId.AIR))
        assertEquals(listOf(CardId.DAILY, CardId.RAIN), p.orderedCards.take(2))
        assertEquals(CardId.entries.size, p.orderedCards.size)
        assertFalse(CardId.AIR in p.shownCards)
    }

    @Test fun presetsLeaveOtherSettingsAlone() {
        val mine = UiPrefs(temp = TempUnit.C, days = 10, refreshMinutes = 60, contrast = Contrast.HIGH, radar = RadarPrefs(product = Product.TOPS, overlays = setOf(Overlay.QUAKES)))
        for (preset in LookPreset.entries) {
            val p = preset.applyTo(mine)
            assertEquals(preset.name, listOf(TempUnit.C, 10, 60, Product.TOPS, setOf(Overlay.QUAKES)), listOf(p.temp, p.days, p.refreshMinutes, p.radar.product, p.radar.overlays))
        }
        assertTrue(LookPreset.WALLPAPER.applyTo(mine).dynamicColor)
        assertEquals(Contrast.HIGH, mine.surprise(Random(1)).contrast)
        assertEquals(LookPreset.entries.size, LookPreset.entries.map { it.applyTo(UiPrefs()) }.distinct().size)
    }

    @Test fun unitsFollowTheRegionUntilChosen() {
        assertEquals(TempUnit.F, UiPrefs().units(Locale.US, false).temp)
        assertEquals(SpeedUnit.KMH, UiPrefs().units(Locale.GERMANY, true).speed)
        val mixed = UiPrefs(temp = TempUnit.C, clock = Clock.H24).units(Locale.US, false)
        assertEquals(TempUnit.C, mixed.temp)
        assertEquals(SpeedUnit.MPH, mixed.speed)
        assertTrue(mixed.h24)
        assertFalse(UiPrefs(clock = Clock.H12).units(Locale.GERMANY, true).h24)
    }
}
