package com.yet1other.bit.data.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DisplayTextTest {

    @Test
    fun whitespaceOnlyIsNoText() {
        assertNull(DisplayText.message(" \n\t "))
        assertNull(DisplayText.nickname("   "))
    }

    @Test
    fun controlCharactersGoAndATabIsASpace() {
        assertEquals("a b c", DisplayText.message("a\u0000\u0007 b\tc\u007F\u0085"))
        assertNull(DisplayText.message("\u0001\u0002"))
    }

    @Test
    fun aMessageKeepsItsLineBreaksAndANicknameIsOneLine() {
        assertEquals("one\ntwo", DisplayText.message("one\r\ntwo"))
        assertEquals("Al ex", DisplayText.nickname("Al\nex"))
    }

    @Test
    fun bidiControlsGo() {
        assertEquals("Alexevil", DisplayText.nickname("Alex\u202Eevil"))
        assertEquals("ab", DisplayText.message("\u2066a\u202Ab\u202C\u2069"))
        assertNull(DisplayText.nickname("\u202E\u202C"))
    }

    @Test
    fun arabicAndHebrewComeThroughUnchanged() {
        val arabic = "مرحبا، هل نقطة الماء مفتوحة؟ 20:00"
        val hebrew = "שלום! נקודת המים פתוחה עד 20:00"
        assertEquals(arabic, DisplayText.message(arabic))
        assertEquals(hebrew, DisplayText.message(hebrew))
        assertEquals("سارة", DisplayText.nickname("سارة"))
        assertEquals("דנה", DisplayText.nickname("דנה"))
    }

    @Test
    fun theBidiMarksStay() {
        val rlm = "שלום!\u200F"
        assertEquals(rlm, DisplayText.message(rlm))
        assertEquals("Alex\u200E", DisplayText.nickname("Alex\u200E"))
        assertEquals("\u061C١٢٣", DisplayText.message("\u061C١٢٣"))
    }

    @Test
    fun onlyMarksAndSpacesIsNoText() {
        assertNull(DisplayText.nickname("\u200F \u200E"))
        assertNull(DisplayText.message(" \u061C "))
    }

    @Test
    fun onlyInvisibleCharactersIsNoText() {
        assertNull(DisplayText.nickname("\u3164"), "Hangul filler")
        assertNull(DisplayText.nickname("\u2800\u2800"), "braille blank")
        assertNull(DisplayText.nickname("\u200B \u2060\uFEFF"), "zero-width space, word joiner, BOM")
        assertNull(DisplayText.nickname("\uDB40\uDC20\uFE0F"), "a tag character and a variation selector")
        assertNull(DisplayText.message("\u00AD\u115F"))
    }

    @Test
    fun invisibleCharactersInsideAVisibleNameAreKeptForDisplay() {
        // The shown text stays as typed; the mapper drops them only to compare names (finding 3).
        assertEquals("Alex\u200B", DisplayText.nickname("Alex\u200B"))
        assertEquals("Alex\u2060", DisplayText.nickname("Alex\u2060"))
    }

    @Test
    fun ordinaryTextIsKept() {
        assertEquals("Привет 👋 #4", DisplayText.message("  Привет 👋 #4 "))
    }
}
