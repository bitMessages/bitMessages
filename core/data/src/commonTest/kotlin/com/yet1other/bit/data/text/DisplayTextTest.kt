package com.yet1other.bit.data.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DisplayTextTest {

    @Test
    fun whitespaceOnlyIsNoText() {
        assertNull(DisplayText.message(" \n\t "))
        assertNull(DisplayText.message("   "))
    }

    @Test
    fun controlCharactersGoAndATabIsASpace() {
        assertEquals("a b c", DisplayText.message("a\u0000\u0007 b\tc\u007F\u0085"))
        assertNull(DisplayText.message("\u0001\u0002"))
    }

    @Test
    fun aMessageKeepsItsLineBreaks() {
        assertEquals("one\ntwo", DisplayText.message("one\r\ntwo"))
    }

    @Test
    fun bidiControlsGo() {
        assertEquals("Alexevil", DisplayText.message("Alex\u202Eevil"))
        assertEquals("ab", DisplayText.message("\u2066a\u202Ab\u202C\u2069"))
        assertNull(DisplayText.message("\u202E\u202C"))
    }

    @Test
    fun arabicAndHebrewComeThroughUnchanged() {
        val arabic = "مرحبا، هل نقطة الماء مفتوحة؟ 20:00"
        val hebrew = "שלום! נקודת המים פתוחה עד 20:00"
        assertEquals(arabic, DisplayText.message(arabic))
        assertEquals(hebrew, DisplayText.message(hebrew))
    }

    @Test
    fun theBidiMarksStay() {
        val rlm = "שלום!\u200F"
        assertEquals(rlm, DisplayText.message(rlm))
        assertEquals("Alex\u200E", DisplayText.message("Alex\u200E"))
        assertEquals("\u061C١٢٣", DisplayText.message("\u061C١٢٣"))
    }

    @Test
    fun onlyMarksAndSpacesIsNoText() {
        assertNull(DisplayText.message("\u200F \u200E"))
        assertNull(DisplayText.message(" \u061C "))
    }

    @Test
    fun onlyInvisibleCharactersIsNoText() {
        assertNull(DisplayText.message("\u3164"), "Hangul filler")
        assertNull(DisplayText.message("\u2800\u2800"), "braille blank")
        assertNull(DisplayText.message("\u200B \u2060\uFEFF"), "zero-width space, word joiner, BOM")
        assertNull(DisplayText.message("\uDB40\uDC20\uFE0F"), "a tag character and a variation selector")
        assertNull(DisplayText.message("\u00AD\u115F"))
    }

    @Test
    fun invisibleCharactersInsideVisibleTextAreKept() {
        assertEquals("Alex\u200B", DisplayText.message("Alex\u200B"))
        assertEquals("Alex\u2060", DisplayText.message("Alex\u2060"))
    }

    @Test
    fun ordinaryTextIsKept() {
        assertEquals("Привет 👋 #4", DisplayText.message("  Привет 👋 #4 "))
    }
}
