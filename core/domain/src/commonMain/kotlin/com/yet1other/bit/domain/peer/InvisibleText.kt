package com.yet1other.bit.domain.peer

/**
 * Code points that render as nothing, so they can hide in a name: Unicode's Default_Ignorable_Code_Point (ICU 79,
 * Unicode 18) and symbols that look empty: U+2800 BRAILLE PATTERN BLANK, U+1D159 MUSICAL SYMBOL NULL NOTEHEAD and the
 * blank hieroglyphs U+13441 and U+13442.
 */
object InvisibleText {
    fun contains(codePoint: Int): Boolean = RANGES.any { codePoint in it }

    private val RANGES =
        listOf(
            0x00AD..0x00AD,
            0x034F..0x034F,
            0x061C..0x061C,
            0x115F..0x1160,
            0x17B4..0x17B5,
            0x180B..0x180F,
            0x200B..0x200F,
            0x202A..0x202E,
            0x2060..0x206F,
            0x2800..0x2800,
            0x3164..0x3164,
            0xFE00..0xFE0F,
            0xFEFF..0xFEFF,
            0xFFA0..0xFFA0,
            0xFFF0..0xFFF8,
            0x13441..0x13442,
            0x1BCA0..0x1BCA3,
            0x1D159..0x1D159,
            0x1D173..0x1D17A,
            0xE0000..0xE0FFF,
        )
}
