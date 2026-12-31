package com.yet1other.bit.ui.screens.tab.chats.main

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The chip with a 90 dp text is 138 dp wide, 8 dp after the title. */
class ChipTextFitsTest {

    @Test
    fun theTextStaysWhileTheTitleIsWholeBesideIt() {
        assertTrue(chipTextFits(row = 266.dp, title = 120.dp, chipText = 90.dp, circles = 0))
        assertFalse(chipTextFits(row = 265.dp, title = 120.dp, chipText = 90.dp, circles = 0))
    }

    @Test
    fun theCirclesTakeTheirRoomFirst() {
        assertTrue(chipTextFits(row = 322.dp, title = 120.dp, chipText = 90.dp, circles = 1))
        assertFalse(chipTextFits(row = 321.dp, title = 120.dp, chipText = 90.dp, circles = 1))
        assertTrue(chipTextFits(row = 378.dp, title = 120.dp, chipText = 90.dp, circles = 2))
        assertFalse(chipTextFits(row = 377.dp, title = 120.dp, chipText = 90.dp, circles = 2))
    }
}
