package com.yet1other.bit.ui.screens.call.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TileAreaTest {
    private val area = TileArea(width = 400f, height = 800f, tile = Size(100f, 120f), margin = 12f)

    @Test
    fun aTileGoesToTheNearestSideAndKeepsItsHeight() {
        assertEquals(Offset(12f, 300f), area.settled(Offset(140f, 300f)))
        assertEquals(Offset(288f, 300f), area.settled(Offset(160f, 300f)))
    }

    @Test
    fun aTileStaysOnTheScreenWithAllOfItsHeight() {
        assertEquals(Offset(12f, 12f), area.settled(Offset(0f, -50f)))
        assertEquals(Offset(12f, 668f), area.settled(Offset(0f, 790f)))
    }

    @Test
    fun anAreaLowerThanTheTileKeepsItAtTheTop() {
        assertEquals(12f, area.copy(height = 100f).settled(Offset(0f, 90f)).y)
    }

    @Test
    fun aTileHalfOverASideLeavesThere() {
        assertEquals(-100f, area.thrownTo(Offset(-50f, 300f)))
        assertEquals(400f, area.thrownTo(Offset(350f, 300f)))
    }

    @Test
    fun aTileThatIsMostlyInsideStays() {
        assertNull(area.thrownTo(Offset(-30f, 300f)))
        assertNull(area.thrownTo(Offset(330f, 300f)))
    }
}
