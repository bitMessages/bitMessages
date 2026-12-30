package com.yet1other.bit.feature.chat.sheet.emoji

import com.yet1other.bit.feature.chat.sheet.emoji.EmojiPickerComponent.EmojiCategory

/** Sample emoji for the Preview picker: the design's Recent and Smileys rows, a few of each other category. */
internal object PreviewEmojiCatalog {

    class Entry(val emoji: String, val name: String, val keywords: List<String> = emptyList())

    val recent: List<String> = listOf("👍", "❤️", "😂", "🔥", "🙏", "🎉", "👀")

    val categories: Map<EmojiCategory, List<Entry>> =
        linkedMapOf(
            EmojiCategory.Smileys to
                listOf(
                    Entry("😀", "grinning face"),
                    Entry("😄", "grinning face with smiling eyes"),
                    Entry("😅", "grinning face with sweat"),
                    Entry("🤣", "rolling on the floor laughing"),
                    Entry("😉", "winking face"),
                    Entry("😊", "smiling face with smiling eyes"),
                    Entry("🥰", "smiling face with hearts"),
                    Entry("😍", "smiling face with heart-eyes"),
                    Entry("😘", "face blowing a kiss"),
                    Entry("😜", "winking face with tongue"),
                    Entry("🤗", "smiling face with open hands"),
                    Entry("🤭", "face with hand over mouth"),
                    Entry("🤔", "thinking face"),
                    Entry("😎", "smiling face with sunglasses"),
                    Entry("🙃", "upside-down face"),
                    Entry("🤯", "exploding head"),
                    Entry("🥺", "pleading face"),
                    Entry("🤐", "zipper-mouth face"),
                    Entry("😴", "sleeping face"),
                    Entry("😷", "face with medical mask"),
                    Entry("🥵", "hot face"),
                    Entry("🥶", "cold face"),
                    Entry("😵", "face with crossed-out eyes"),
                    Entry("😠", "angry face"),
                    Entry("😱", "face screaming in fear"),
                    Entry("😬", "grimacing face"),
                    Entry("😮", "face with open mouth"),
                    Entry("😢", "crying face"),
                    Entry("😂", "face with tears of joy"),
                    Entry("👍", "thumbs up"),
                    Entry("🙏", "folded hands"),
                    Entry("👀", "eyes"),
                    Entry("👏", "clapping hands"),
                    Entry("🤝", "handshake"),
                ),
            EmojiCategory.Animals to
                listOf(
                    Entry("🐶", "dog face"),
                    Entry("🐱", "cat face"),
                    Entry("🦊", "fox"),
                    Entry("🐻", "bear"),
                ),
            EmojiCategory.Food to
                listOf(
                    Entry("🍎", "red apple"),
                    Entry("🍞", "bread"),
                    Entry("☕", "hot beverage"),
                    Entry("🍲", "pot of food"),
                ),
            EmojiCategory.Travel to
                listOf(
                    Entry("🔥", "fire"),
                    Entry("🚒", "fire engine"),
                    Entry("⛺", "tent"),
                    Entry("🏕️", "camping"),
                ),
            EmojiCategory.Activities to
                listOf(
                    Entry("🎆", "fireworks"),
                    Entry("🎇", "sparkler", keywords = listOf("fire")),
                    Entry("🧨", "firecracker"),
                    Entry("🎉", "party popper"),
                ),
            EmojiCategory.Objects to
                listOf(
                    Entry("🧯", "fire extinguisher"),
                    Entry("🔦", "flashlight"),
                    Entry("🔋", "battery"),
                    Entry("🗺️", "world map"),
                ),
            EmojiCategory.Symbols to
                listOf(
                    Entry("❤️", "red heart"),
                    Entry("💯", "hundred points"),
                    Entry("✅", "check mark button"),
                ),
            EmojiCategory.Flags to
                listOf(
                    Entry("🏁", "chequered flag"),
                    Entry("🚩", "triangular flag"),
                    Entry("🏳️", "white flag"),
                ),
        )

    private val all: List<Entry> = categories.values.flatten().distinctBy { it.emoji }

    fun nameOf(emoji: String): String = all.firstOrNull { it.emoji == emoji }?.name ?: emoji

    /** Name or keyword matches, case-insensitive; each emoji once. */
    fun search(query: String): List<Entry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return all.filter { entry -> q in entry.name || entry.keywords.any { it.startsWith(q) } }
    }
}
