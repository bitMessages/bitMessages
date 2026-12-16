package com.yet1other.bit.ui.screens.chat.emojipack

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EmojiPackKeysTest {
    @Test
    fun theFirstEmojiOfTelegramsOrderHasKeyZero() {
        assertEquals(0, EmojiPackKeys.key("😀"))
        assertEquals(EmojiPackKeys.PAGE, EmojiPackKeys.key("🐶"))
    }

    @Test
    fun theVariationSelectorIsIgnoredLikeTelegramDoes() {
        assertNotNull(EmojiPackKeys.key("❤"))
        assertEquals(EmojiPackKeys.key("❤"), EmojiPackKeys.key("❤️"))
    }

    @Test
    fun splitFindsEachEmojiIncludingSkinTonesAndFamilies() {
        val keys = EmojiPackKeys.split("👍🏻 👨‍👩‍👧❤️")
        assertNotNull(keys)
        assertEquals(listOf(EmojiPackKeys.key("👍🏻"), EmojiPackKeys.key("👨‍👩‍👧"), EmojiPackKeys.key("❤")), keys)
    }

    @Test
    fun anyTextThatIsNotAnEmojiMeansNoImages() {
        assertNull(EmojiPackKeys.split("hi 👋"))
        assertNull(EmojiPackKeys.split("   "))
    }
}
