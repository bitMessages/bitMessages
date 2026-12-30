package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the empty state of a list goes ([emptyTop]). */
class EmptyTopTest {

    @Test
    fun withRoomItStaysInTheMiddle() =
        assertEquals(300, emptyTop(centred = 300, before = 100, body = 200, after = 50, room = 700))

    @Test
    fun itGoesUpToStayOverTheBar() =
        assertEquals(150, emptyTop(centred = 300, before = 100, body = 200, after = 50, room = 400))

    @Test
    fun itNeverCoversTheRowsOverIt() {
        assertEquals(350, emptyTop(centred = 300, before = 350, body = 200, after = 0, room = 700))
        assertEquals(
            100,
            emptyTop(centred = 20, before = 100, body = 600, after = 0, room = 400),
            "too tall: it scrolls",
        )
    }
}
