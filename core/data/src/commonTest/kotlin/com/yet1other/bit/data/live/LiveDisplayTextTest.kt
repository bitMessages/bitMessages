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
    fun onlyInvisibleCharactersIsNoText() {
        assertNull(LiveDisplayText.nickname("\u3164"), "Hangul filler")
        assertNull(LiveDisplayText.nickname("\u2800\u2800"), "braille blank")
        assertNull(LiveDisplayText.nickname("\u200B \u2060\uFEFF"), "zero-width space, word joiner, BOM")
        assertNull(LiveDisplayText.nickname("\uDB40\uDC20\uFE0F"), "a tag character and a variation selector")
        assertNull(LiveDisplayText.message("\u00AD\u115F"))
    }

    @Test
    fun invisibleCharactersInsideAVisibleNameAreKeptForDisplay() {
        // The shown text stays as typed; the mapper drops them only to compare names (finding 3).
        assertEquals("Alex\u200B", LiveDisplayText.nickname("Alex\u200B"))
        assertEquals("Alex\u2060", LiveDisplayText.nickname("Alex\u2060"))
    }

    @Test
    fun ordinaryTextIsKept() {
        assertEquals("Привет 👋 #4", LiveDisplayText.message("  Привет 👋 #4 "))
    }
}
