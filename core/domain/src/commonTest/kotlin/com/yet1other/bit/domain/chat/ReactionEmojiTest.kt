package com.yet1other.bit.domain.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReactionEmojiTest {

    @Test
    fun emojiOfEveryShapeAreReactions() {
        listOf(
                "👍",
                "❤️",
                "❤",
                "😂",
                "🔥",
                "©️",
                "™️",
                "⭐",
                "👍🏽", // skin tone
                "👨‍👩‍👧‍👦", // ZWJ family, 25 B
                "🏳️‍🌈", // ZWJ with VS16
                "🇬🇪", // regional indicator pair
                "🏴󠁧󠁢󠁳󠁣󠁴\uDB40\uDC7F", // tag sequence (Scotland)
                "1️⃣",
                "#⃣",
                "*️⃣", // keycaps
            )
            .forEach { assertTrue(ReactionEmoji.isValid(it), "valid: $it") }
    }

    @Test
    fun everyShapeOfOneEmojiPasses() {
        listOf(
                "👩‍❤️‍💋‍👨", // kiss: four elements, the longest chain
                "🧑🏻‍❤️‍💋‍🧑🏿", // kiss with two skin tones: 35 B, the longest emoji
                "👩‍❤️‍👨", // couple with heart
                "👨‍👩‍👧",
                "👩‍👩‍👦‍👦",
                "🧑‍🧑‍🧒‍🧒", // families, people repeated
                "🧑🏻‍🤝‍🧑🏿",
                "🫱🏻‍🫲🏼", // two skin tones in one sequence
                "🧑🏻‍🤝‍🧑🏻",
                "👨🏻‍🤝‍👨🏿", // same tones where Unicode has them, different where it needs them
                "👩‍❤‍💋‍👨", // without U+FE0F
                "👩🏽‍💻",
                "🏃🏻‍♀️",
                "⛹🏿‍♂️",
                "🚶‍➡️", // a toned person with an object, a sign or a direction
                "🏴‍☠️",
                "🏳️‍⚧️",
                "👁️‍🗨️",
                "😮‍💨",
                "❤️‍🔥",
                "🐈‍⬛", // other ZWJ sequences
                "🇺🇸",
                "🇯🇵",
                "🇺🇦", // flags
                tagFlag("gbeng"),
                tagFlag("gbwls"), // England and Wales
                "👍🏿", // thumbs up, darkest tone
            )
            .forEach { assertTrue(ReactionEmoji.isValid(it), "valid: $it") }
    }

    @Test
    fun wordsPunctuationAndInvisibleCharactersAreNot() {
        listOf(
                "да",
                "привет",
                "中文",
                "ok",
                "!!!",
                "$$",
                "<>",
                "1",
                "#",
                "‮", // RIGHT-TO-LEFT OVERRIDE
                "​", // ZERO WIDTH SPACE
                "️",
                "‍",
                "⃣",
                "🏽", // a joiner or modifier alone
                "👍‮",
                "👍​",
                "👍да",
                "👍 ", // an emoji with something else
                "1x⃣",
                "1⃣⃣",
                "11⃣", // broken keycaps
                "\uD83D", // a lone surrogate
                "",
                " ",
                "👍".repeat(9), // 36 B, over the limit
            )
            .forEach { assertFalse(ReactionEmoji.isValid(it), "invalid: ${it.map { c -> c.code.toString(16) }}") }
    }

    @Test
    fun severalEmojiOrHiddenTextInOneReactionAreNot() {
        listOf(
                "👍".repeat(8), // eight thumbs in 32 B: one reaction must not carry eight
                "👍👍",
                "😂🔥",
                "👍🏽👍🏽", // emoji side by side
                "🇬🇪🇬🇪",
                "🇬🇪🇺🇸",
                "🇬",
                "🇬🇪🇺", // stacked or broken flags
                "1⃣1⃣",
                "👍1⃣", // keycap with something else
                "👍" + tags("secrets"), // tags after an emoji carry 7 hidden letters
                "👍" + tags("hi") + "\uDB40\uDC7F", // the same, closed with the cancel tag
                "🏴" + tags("hidden") + "\uDB40\uDC7F", // a tag flag that is not England, Scotland or Wales
                "🏴" + tags("gbsct"), // Scotland without its cancel tag
                "🏴" + tags("gbsct") + "👍", // an emoji where the cancel tag belongs
                tagFlag("gbsct") + "👍", // something after a tag flag
                "👍🏻🏻",
                "👍🏻️",
                "👍️️", // two modifiers on one element
                "👍‍👍‍👍‍👍‍👍", // five elements: no recommended sequence is that long
                "👍‍",
                "‍👍",
                "👍‍‍👍", // a joiner at an end, or two in a row
                "🇬🇪‍🇺🇸",
                "1⃣‍👍", // flags and keycaps do not join
                "🇦🇦",
                "🇽🇽",
                "🇿🇿", // regional indicators that are no recommended flag
                "👍‍👍",
                "👍‍👎‍👍",
                "😂‍🔥‍😂‍🔥",
                "🇬🇪‍🔥", // made-up ZWJ chains: several emoji on a phone
                "👩‍❤️🏻‍👨", // a tone on an element that takes none
                "😀🏻",
                "❤🏿",
                "🔥🏽", // a tone on an emoji that takes none: two glyphs on a phone
                "🧑🏻‍🤝‍🧑", // a tone on one person of two
                "👨‍🤝‍👨",
                "👨🏼‍🤝‍👨🏼", // exists only with two different tones (one tone is 👬🏼)
            )
            .forEach { assertFalse(ReactionEmoji.isValid(it), "invalid: ${it.map { c -> c.code.toString(16) }}") }
    }

    @Test
    fun everyRecommendedFlagPasses() {
        val flags = ReactionEmojiData.FLAGS.chunked(2)
        assertEquals(258, flags.size)
        flags.forEach { code ->
            val flag = buildString { code.forEach { appendPoint(0x1F1E6 + (it - 'A')) } }
            assertTrue(ReactionEmoji.isValid(flag), "flag $code")
        }
    }

    @Test
    fun everyRecommendedZwjSequencePassesWithTheTonesUnicodeGivesIt() {
        assertEquals(254, ReactionEmojiData.ZWJ_SEQUENCES.size)
        ReactionEmojiData.ZWJ_SEQUENCES.forEach { line ->
            val parts = line.split(' ')
            val tonedOnly = parts.last() == "!"
            val elements = if (tonedOnly) parts.dropLast(1) else parts
            fun sequence(tone: (Int) -> Int?) = buildString {
                elements.forEachIndexed { index, element ->
                    if (index > 0) append('\u200D')
                    appendPoint(element.removeSuffix("*").toInt(16))
                    if (element.endsWith('*')) tone(index)?.let { appendPoint(it) }
                }
            }
            val untoned = sequence { null }
            assertEquals(!tonedOnly || elements.none { it.endsWith('*') }, ReactionEmoji.isValid(untoned), line)
            if (elements.any { it.endsWith('*') }) {
                assertTrue(ReactionEmoji.isValid(sequence { 0x1F3FB + it % 5 }), "toned $line")
            }
        }
    }

    @Test
    fun everyEmojiThatTakesASkinToneTakesEachOfTheFive() {
        val ranges = ReactionEmojiData.MODIFIER_BASES
        val bases = (0 until ranges.size / 2).flatMap { ranges[2 * it]..ranges[2 * it + 1] }
        assertEquals(131, bases.size)
        bases.forEach { base ->
            (0x1F3FB..0x1F3FF).forEach { tone ->
                assertTrue(
                    ReactionEmoji.isValid(
                        buildString {
                            appendPoint(base)
                            appendPoint(tone)
                        },
                    ),
                    base.toString(16),
                )
            }
        }
    }

    /** ASCII letters as tag characters, U+E0000 + the letter's code. */
    private fun tags(text: String): String = buildString {
        text.forEach { appendPoint(0xE0000 + it.code) }
    }

    private fun tagFlag(name: String): String = "🏴" + tags(name) + "\uDB40\uDC7F"

    /** A code point as UTF-16 (on the JVM StringBuilder has its own appendCodePoint, so another name). */
    private fun StringBuilder.appendPoint(point: Int) {
        if (point < 0x10000) {
            append(point.toChar())
            return
        }
        val v = point - 0x10000
        append((0xD800 + (v shr 10)).toChar())
        append((0xDC00 + (v and 0x3FF)).toChar())
    }
}
