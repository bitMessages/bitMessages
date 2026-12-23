package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The chip with a 90 dp text is 138 dp wide, 8 dp after the title. */
class ChipTextFitsTest {

    @Test
    fun theTextStaysWhileTheTitleIsWholeBesideIt() {
        assertTrue(chipTextFits(row = 266.dp, title = 120.dp, chipText = 90.dp, withSearch = false))
        assertFalse(chipTextFits(row = 265.dp, title = 120.dp, chipText = 90.dp, withSearch = false))
    }

    @Test
    fun theSearchCircleTakesItsRoomFirst() {
        assertTrue(chipTextFits(row = 322.dp, title = 120.dp, chipText = 90.dp, withSearch = true))
        assertFalse(chipTextFits(row = 321.dp, title = 120.dp, chipText = 90.dp, withSearch = true))
    }
}
