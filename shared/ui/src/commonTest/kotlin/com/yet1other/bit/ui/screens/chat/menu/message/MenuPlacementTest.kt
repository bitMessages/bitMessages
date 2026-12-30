package com.yet1other.bit.ui.screens.chat.menu.message

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A 2000 px screen with a 100 px safe area at each end, a 60 px reaction row, a 400 px list, 10 px gaps. */
class MenuPlacementTest {
    private val minTop = 100
    private val maxBottom = 1900

    private fun place(bubbleTop: Int?, bubbleBottom: Int?, tapY: Int? = null, rowHeight: Int = 60) =
        placeMenu(minTop, maxBottom, gap = 10, rowHeight = rowHeight, listHeight = 400, bubbleTop, bubbleBottom, tapY)

    private fun assertOnScreen(p: MenuPlacement, rowHeight: Int = 60) {
        assertTrue(p.rowTop >= minTop, "row at ${p.rowTop}")
        assertTrue(p.listTop + 400 <= maxBottom, "list ends at ${p.listTop + 400}")
        assertTrue(p.rowTop + rowHeight <= p.listTop, "row overlaps the list")
    }

    @Test
    fun aShortBubbleGetsTheRowAboveAndTheListUnder() {
        assertEquals(MenuPlacement(rowTop = 430, listTop = 610), place(bubbleTop = 500, bubbleBottom = 600))
    }

    @Test
    fun nearTheBottomTheListGoesAboveTheBubble() {
        assertEquals(MenuPlacement(rowTop = 1120, listTop = 1190), place(bubbleTop = 1600, bubbleBottom = 1700))
    }

    @Test
    fun aMessageTallerThanTheScreenOpensTheMenuAtTheTapWhereverItIsScrolled() {
        // Only the top of the message is on screen, tapped near the bottom of the screen.
        val top = place(bubbleTop = 300, bubbleBottom = 6000, tapY = 1700)
        assertOnScreen(top)
        // The middle of the message fills the screen; tapped near the top.
        val middle = place(bubbleTop = -2000, bubbleBottom = 4000, tapY = 200)
        assertOnScreen(middle)
        // Tapped in the middle: the row ends just above the touch and the list starts at it.
        assertEquals(
            MenuPlacement(rowTop = 930, listTop = 1000),
            place(bubbleTop = -2000, bubbleBottom = 4000, tapY = 1000),
        )
    }

    @Test
    fun withoutATapTheMenuGoesToTheMiddleOfTheVisiblePart() {
        val p = place(bubbleTop = -5000, bubbleBottom = 1600)
        assertEquals(MenuPlacement(rowTop = 780, listTop = 850), p)
    }

    @Test
    fun withoutReactionsThereIsNoRowGapAndWithoutABubbleTheMenuIsCentred() {
        assertEquals(MenuPlacement(rowTop = 1000, listTop = 1000), place(-2000, 4000, tapY = 1000, rowHeight = 0))
        assertEquals(MenuPlacement(rowTop = 765, listTop = 835), place(bubbleTop = null, bubbleBottom = null))
    }
}
