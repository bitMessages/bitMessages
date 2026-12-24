package com.yet1other.bit.ui.screens.chat.component

import kotlin.test.Test
import kotlin.test.assertEquals

class NotoEmojiTest {
    @Test
    fun fileNamesAreLowercaseHexCodePointsJoinedByUnderscore() {
        assertEquals(listOf("1f602"), NotoEmoji.fileNames("😂"))
        assertEquals(listOf("1f44d_1f3fb"), NotoEmoji.fileNames("👍🏻"))
    }

    @Test
    fun aNameWithTheVariationSelectorFallsBackToOneWithout() {
        assertEquals(listOf("2764_fe0f", "2764"), NotoEmoji.fileNames("❤️"))
        assertEquals(emptyList(), NotoEmoji.fileNames(""))
    }
}
