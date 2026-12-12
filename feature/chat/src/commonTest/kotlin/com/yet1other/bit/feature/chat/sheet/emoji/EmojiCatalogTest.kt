package com.yet1other.bit.feature.chat.sheet.emoji

import com.yet1other.bit.domain.chat.ReactionEmoji
import com.yet1other.bit.feature.chat.QuickReaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EmojiCatalogTest {

    private val all = EmojiCatalog.categories.values.flatten()

    /** The wire rule: every emoji the picker offers can be sent. */
    @Test
    fun everyEmojiIsAValidReaction() {
        val invalid = all.filterNot { ReactionEmoji.isValid(it.emoji) }
        assertTrue(invalid.isEmpty(), "invalid: ${invalid.map { it.name }}")
    }

    @Test
    fun everyEmojiAppearsOnceWithAName() {
        assertEquals(all.size, all.map { it.emoji }.toSet().size, "no duplicates")
        assertTrue(all.all { it.name.isNotBlank() && it.name != it.emoji })
        assertTrue(all.size > 500, "a full picker, not a sample")
    }

    @Test
    fun theQuickSixAreInTheCatalog() {
        val emoji = all.map { it.emoji }.toSet()
        assertTrue(QuickReaction.entries.all { it.emoji in emoji })
        assertEquals(QuickReaction.entries.map { it.emoji }, EmojiCatalog.recent)
    }

    @Test
    fun searchMatchesWordStartsInAnyOrder() {
        assertTrue(EmojiCatalog.search("fire").any { it.emoji == "🔥" })
        assertTrue(EmojiCatalog.search("FACE joy").any { it.emoji == "😂" })
        assertTrue(EmojiCatalog.search("joy face").any { it.emoji == "😂" })
        assertTrue(EmojiCatalog.search("ire").none { it.emoji == "🔥" }, "a word start, not a substring")
        assertTrue(EmojiCatalog.search("  ").isEmpty())
    }
}
