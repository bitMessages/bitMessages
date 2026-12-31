package com.yet1other.bit.ui.common

import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ColorPalette
import com.yet1other.bit.resources.AppPalette
import kotlin.test.Test
import kotlin.test.assertEquals

class PaletteOrderTest {
    /** The picker shows them in this order. */
    @Test
    fun bitMessagesIsTheDefaultAndComesFirst() {
        assertEquals(ColorPalette.BitMessages, Appearance().palette)
        assertEquals(ColorPalette.BitMessages, ColorPalette.entries.first())
        assertEquals(AppPalette.entries.toList(), ColorPalette.entries.map { it.toAppPalette() })
    }
}
