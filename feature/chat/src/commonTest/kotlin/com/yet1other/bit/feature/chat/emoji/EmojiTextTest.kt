package com.yet1other.bit.feature.chat.emoji

import kotlin.test.Test
import kotlin.test.assertEquals

class EmojiTextTest {

    @Test
    fun countsSingleEmoji() {
        assertEquals(1, EmojiText.emojiOnlyCount("😂"))
        assertEquals(1, EmojiText.emojiOnlyCount("⭐"))
        assertEquals(1, EmojiText.emojiOnlyCount("❤️"))
    }

    @Test
    fun countsSequencesAsOne() {
        assertEquals(1, EmojiText.emojiOnlyCount("👍🏽"), "skin tone")
        assertEquals(1, EmojiText.emojiOnlyCount("👨‍👩‍👧‍👦"), "ZWJ family")
        assertEquals(1, EmojiText.emojiOnlyCount("🧑🏻‍💻"), "skin tone inside ZWJ")
        assertEquals(1, EmojiText.emojiOnlyCount("🇬🇪"), "flag")
        assertEquals(1, EmojiText.emojiOnlyCount("🏴󠁧󠁢󠁥󠁮󠁧󠁿"), "tag flag")
        assertEquals(1, EmojiText.emojiOnlyCount("1️⃣"), "keycap")
        assertEquals(1, EmojiText.emojiOnlyCount("❤️‍🔥"), "VS16 inside ZWJ")
    }

    @Test
    fun countsSeveralAndAllowsSpaces() {
        assertEquals(2, EmojiText.emojiOnlyCount("🔥🔥"))
        assertEquals(3, EmojiText.emojiOnlyCount(" 🇬🇪 👍🏽\n😂 "))
        assertEquals(4, EmojiText.emojiOnlyCount("😂😂😂😂"))
    }

    @Test
    fun anyOtherCharacterMeansNotEmojiOnly() {
        assertEquals(0, EmojiText.emojiOnlyCount("ok 👍"))
        assertEquals(0, EmojiText.emojiOnlyCount(""))
        assertEquals(0, EmojiText.emojiOnlyCount("   "))
        assertEquals(0, EmojiText.emojiOnlyCount("1"))
        assertEquals(0, EmojiText.emojiOnlyCount("#"))
        assertEquals(0, EmojiText.emojiOnlyCount("©"), "text presentation by default")
        assertEquals(0, EmojiText.emojiOnlyCount("☺"), "text presentation by default")
        assertEquals(0, EmojiText.emojiOnlyCount("☺︎"), "VS15 asks for text")
        assertEquals(0, EmojiText.emojiOnlyCount("🇬"), "a lone regional indicator")
    }

    @Test
    fun bigCountStopsAtThree() {
        assertEquals(1, EmojiText.bigEmojiCount("😂"))
        assertEquals(3, EmojiText.bigEmojiCount("😂😂😂"))
        assertEquals(0, EmojiText.bigEmojiCount("😂😂😂😂"))
        assertEquals(0, EmojiText.bigEmojiCount("hi"))
    }

    @Test
    fun dropLastRemovesWholeEmoji() {
        assertEquals("hi ", EmojiText.dropLast("hi 👨‍👩‍👧‍👦"))
        assertEquals("a", EmojiText.dropLast("a👍🏽"))
        assertEquals("🔥", EmojiText.dropLast("🔥🇬🇪"))
        assertEquals("x", EmojiText.dropLast("x1️⃣"))
        assertEquals("", EmojiText.dropLast("❤️"))
    }

    @Test
    fun dropLastRemovesOneLetterWithItsMarks() {
        assertEquals("ab", EmojiText.dropLast("abc"))
        assertEquals("a", EmojiText.dropLast("aé"))
        assertEquals("", EmojiText.dropLast("𝄞"))
        assertEquals("", EmojiText.dropLast(""))
    }
}
