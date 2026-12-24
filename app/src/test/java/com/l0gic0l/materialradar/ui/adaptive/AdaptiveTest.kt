package com.l0gic0l.materialradar.ui.adaptive

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveTest {
    private fun room(width: Int, height: Int, fold: Fold = Fold()) = roomFor(width.dp, height.dp, fold)

    @Test fun everyKindOfWindowHasItsLayout() {
        assertEquals("a phone", Room.PHONE, room(411, 891))
        assertEquals("a phone held sideways is wide enough but too low for two", Room.RAIL, room(891, 411))
        assertEquals("the outer screen of a foldable", Room.PHONE, room(373, 841))
        assertEquals("unfolded and wide", Room.PAIR, room(841, 701))
        assertEquals("unfolded and nearly square", Room.PAIR, room(852, 883))
        assertEquals("unfolded and narrow", Room.RAIL, room(673, 841))
        assertEquals("half the screen beside another app", Room.PHONE, room(420, 700))
        assertEquals("a tablet", Room.PAIR, room(1280, 800))
    }

    @Test fun postureComesBeforeSize() {
        assertEquals(Room.TABLETOP, room(841, 701, Fold(tabletop = true)))
        assertEquals(Room.BOOK, room(841, 701, Fold(book = true)))
        assertEquals(Room.BOOK, room(589, 800, Fold(book = true)))
    }

    @Test fun theSplitFollowsTheHinge() {
        val hinge = Rect(836f, 0f, 846f, 1402f)
        assertEquals(836 to 846, splitAt(hinge, Offset.Zero, vertical = true, total = 1682))
        // Something that starts to the right of a rail counts from there.
        assertEquals(676 to 686, splitAt(hinge, Offset(160f, 0f), vertical = true, total = 1522))
        assertEquals(701 to 701, splitAt(Rect(0f, 701f, 1682f, 701f), Offset.Zero, vertical = false, total = 1402))
    }

    @Test fun withoutAUsableHingeItIsTheMiddle() {
        assertEquals(800 to 800, splitAt(null, Offset.Zero, vertical = true, total = 1600))
        assertEquals("not laid out yet", 800 to 800, splitAt(Rect(836f, 0f, 846f, 1402f), null, vertical = true, total = 1600))
        assertEquals("one side would be a sliver", 800 to 800, splitAt(Rect(100f, 0f, 110f, 1402f), Offset.Zero, vertical = true, total = 1600))
    }
}
