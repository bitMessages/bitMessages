package com.yet1other.bit.data.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LiveDisplayTextTest {

    @Test
    fun whitespaceOnlyIsNoText() {
        assertNull(LiveDisplayText.message(" \n\t "))
        assertNull(LiveDisplayText.nickname("   "))
    }

    @Test
    fun controlCharactersGoAndATabIsASpace() {
        assertEquals("a b c", LiveDisplayText.message("a\u0000\u0007 b\tc\u007F\u0085"))
        assertNull(LiveDisplayText.message("\u0001\u0002"))
    }

    @Test
    fun aMessageKeepsItsLineBreaksAndANicknameIsOneLine() {
        assertEquals("one\ntwo", LiveDisplayText.message("one\r\ntwo"))
        assertEquals("Al ex", LiveDisplayText.nickname("Al\nex"))
    }

    @Test
    fun bidiControlsGo() {
        assertEquals("Alexevil", LiveDisplayText.nickname("Alex‮evil"))
        assertEquals("ab", LiveDisplayText.message("⁦a‏؜b⁩"))
        assertNull(LiveDisplayText.nickname("‮‬"))
    }

    @Test
    fun ordinaryTextIsKept() {
        assertEquals("Привет 👋 #4", LiveDisplayText.message("  Привет 👋 #4 "))
    }
}
