package com.yet1other.bit.ui.screens.chat.component

import kotlin.test.Test
import kotlin.test.assertEquals

class ComposerCursorTest {

    @Test
    fun textTypedAfterAPickedEmojiGoesBehindIt() {
        val cursor = cursorAfter("Hi", cursor = 2, new = "Hi👋")
        assertEquals("Hi👋 there", "Hi👋".replaceRange(cursor, cursor, " there"))
    }

    @Test
    fun theCursorStaysInTheMiddle() {
        assertEquals("Hi👋".length, cursorAfter("Hi there", cursor = 2, new = "Hi👋 there"))
        assertEquals(2, cursorAfter("Hi👋 there", cursor = 4, new = "Hi there"))
    }

    @Test
    fun anotherTextPutsItAtTheEnd() {
        assertEquals(0, cursorAfter("Hi there", cursor = 8, new = ""))
        assertEquals(0, cursorAfter("Hi there", cursor = 2, new = ""))
        assertEquals(5, cursorAfter("Hi there", cursor = 2, new = "other"))
    }
}
