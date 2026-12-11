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
        assertEquals("Alexevil", LiveDisplayText.nickname("Alex\u202Eevil"))
        assertEquals("ab", LiveDisplayText.message("\u2066a\u202Ab\u202C\u2069"))
        assertNull(LiveDisplayText.nickname("\u202E\u202C"))
    }

    @Test
    fun arabicAndHebrewComeThroughUnchanged() {
        val arabic = "مرحبا، هل نقطة الماء مفتوحة؟ 20:00"
        val hebrew = "שלום! נקודת המים פתוחה עד 20:00"
        assertEquals(arabic, LiveDisplayText.message(arabic))
        assertEquals(hebrew, LiveDisplayText.message(hebrew))
        assertEquals("سارة", LiveDisplayText.nickname("سارة"))
        assertEquals("דנה", LiveDisplayText.nickname("דנה"))
    }

    @Test
    fun theBidiMarksStay() {
        val rlm = "שלום!\u200F"
        assertEquals(rlm, LiveDisplayText.message(rlm))
        assertEquals("Alex\u200E", LiveDisplayText.nickname("Alex\u200E"))
        assertEquals("\u061C١٢٣", LiveDisplayText.message("\u061C١٢٣"))
    }

    @Test
    fun onlyMarksAndSpacesIsNoText() {
        assertNull(LiveDisplayText.nickname("\u200F \u200E"))
        assertNull(LiveDisplayText.message(" \u061C "))
    }

    @Test
    fun ordinaryTextIsKept() {
        assertEquals("Привет 👋 #4", LiveDisplayText.message("  Привет 👋 #4 "))
    }
}
