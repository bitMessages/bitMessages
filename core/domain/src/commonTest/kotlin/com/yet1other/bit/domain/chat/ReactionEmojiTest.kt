package com.yet1other.bit.domain.chat

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReactionEmojiTest {

    @Test
    fun emojiOfEveryShapeAreReactions() {
        listOf(
            "👍", "❤️", "❤", "😂", "🔥", "©️", "™️", "⭐",
            "👍🏽", // skin tone
            "👨‍👩‍👧‍👦", // ZWJ family, 25 B
            "🏳️‍🌈", // ZWJ with VS16
            "🇬🇪", // regional indicator pair
            "🏴󠁧󠁢󠁳󠁣󠁴󠁿", // tag sequence (Scotland)
            "1️⃣", "#⃣", "*️⃣", // keycaps
        ).forEach { assertTrue(ReactionEmoji.isValid(it), "valid: $it") }
    }

    @Test
    fun wordsPunctuationAndInvisibleCharactersAreNot() {
        listOf(
            "да", "привет", "中文", "ok", "!!!", "$$", "<>", "1", "#",
            "‮", // RIGHT-TO-LEFT OVERRIDE
            "​", // ZERO WIDTH SPACE
            "️", "‍", "⃣", "🏽", // a joiner or modifier alone
            "👍‮", "👍​", "👍да", "👍 ", // an emoji with something else
            "1x⃣", "1⃣⃣", "11⃣", // broken keycaps
            "\uD83D", // a lone surrogate
            "", " ",
            "👍".repeat(9), // over 32 B
        ).forEach { assertFalse(ReactionEmoji.isValid(it), "invalid: ${it.map { c -> c.code.toString(16) }}") }
    }
}
