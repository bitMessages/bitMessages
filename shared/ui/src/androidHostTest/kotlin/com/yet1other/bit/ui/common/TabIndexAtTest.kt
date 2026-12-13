package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class TabIndexAtTest {

    private val slot = 72f
    private val width = slot * 4

    private fun tabAt(touchX: Float, rtl: Boolean) = tabIndexAt(fromStartEdge(touchX, width, rtl), slot, 4)

    @Test
    fun left_to_right_the_leftmost_slot_is_the_first_tab() {
        assertEquals(0, tabAt(10f, rtl = false))
        assertEquals(3, tabAt(width - 10f, rtl = false))
    }

    @Test
    fun right_to_left_the_rightmost_slot_is_the_first_tab() {
        assertEquals(0, tabAt(width - 10f, rtl = true))
        assertEquals(1, tabAt(width - slot - 10f, rtl = true))
        assertEquals(3, tabAt(10f, rtl = true))
    }

    @Test
    fun touches_past_either_end_stay_on_the_end_tabs() {
        assertEquals(0, tabAt(-5f, rtl = false))
        assertEquals(3, tabAt(width + 5f, rtl = false))
        assertEquals(3, tabAt(-5f, rtl = true))
        assertEquals(0, tabAt(width + 5f, rtl = true))
    }
}
