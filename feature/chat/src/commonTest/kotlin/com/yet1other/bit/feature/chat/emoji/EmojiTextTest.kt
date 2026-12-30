package com.yet1other.bit.feature.chat.emoji

import com.yet1other.bit.feature.chat.sheet.emoji.EmojiCatalog
import kotlin.test.Test
import kotlin.test.assertEquals

class EmojiTextTest {

    @Test
    fun aSequenceIsOneEmoji() {
        listOf("😂", "⭐", "❤️", "👍🏽", "👨‍👩‍👧‍👦", "🧑🏻‍💻", "🇬🇪", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "1️⃣", "❤️‍🔥").forEach {
            assertEquals(listOf(it), EmojiText.bigEmoji(it))
        }
    }

    @Test
    fun upToThreeEmojiAreBigAndSpacesBetweenThemAreDropped() {
        assertEquals(listOf("🔥", "🔥"), EmojiText.bigEmoji("🔥🔥"))
        assertEquals(listOf("🇬🇪", "👍🏽", "😂"), EmojiText.bigEmoji(" 🇬🇪 👍🏽  😂 "))
        assertEquals(emptyList(), EmojiText.bigEmoji("😂😂😂😂"))
    }

    @Test
    fun anyOtherCharacterMeansNoBigEmoji() {
        assertNotBig("ok 👍", "", "   ", "1", "#", "hi")
        // Text presentation by default, VS15 asks for text, a lone regional indicator.
        assertNotBig("©", "☺", "☺\uFE0E", "🇬")
    }

    @Test
    fun aPeersLongJoinedSequenceIsNotOneBigEmoji() =
        assertNotBig(List(580) { "👨" }.joinToString("\u200D"), "👨\u200D👨\u200D👨")

    @Test
    fun lineBreaksBetweenEmojiMeanNoBigEmoji() =
        assertNotBig("😂" + "\n".repeat(4_000) + "😂", "😂\n😂", "😂\r😂", "😂\u2028😂", "😂\n")

    @Test
    fun hiddenTagCharactersMeanNoBigEmoji() =
        assertNotBig("😂" + "\uDB40\uDC41".repeat(500), "😂\uDB40\uDC41", "🏴\uDB40\uDC41\uDB40\uDC7F")

    @Test
    fun squaredLettersTilesAndUnassignedCodePointsAreNotEmoji() =
        assertNotBig("🅷🅸", "🄰", "🀀", "\uD83E\uDF00", "\uD83F\uDC00", "\uD83F\uDFFD")

    @Test
    fun everyEmojiOfTheCatalogIsOneBigEmojiAndIsDeletedWhole() {
        val all = EmojiCatalog.categories.values.flatten().map { it.emoji }
        assertEquals(emptyList(), all.filter { EmojiText.bigEmoji(it) != listOf(it) })
        assertEquals(emptyList(), all.filter { EmojiText.dropLast("a$it") != "a" })
    }

    private fun assertNotBig(vararg texts: String) = texts.forEach {
        assertEquals(emptyList(), EmojiText.bigEmoji(it), it.take(20))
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
