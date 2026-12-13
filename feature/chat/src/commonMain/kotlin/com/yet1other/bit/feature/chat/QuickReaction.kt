package com.yet1other.bit.feature.chat

/**
 * The quick reaction row of the message menu, in design order. System emoji font; the UI names each one for screen
 * readers ("React with thumbs up", Reactions spec). The wire carries the emoji itself as UTF-8 (REACTION 0x04, ADR
 * draft 2026-12-11), so any emoji works and this order is only the row's.
 */
enum class QuickReaction(val emoji: String) {
    ThumbsUp("👍"),
    RedHeart("❤️"),
    Joy("😂"),
    OpenMouth("😮"),
    Cry("😢"),
    FoldedHands("🙏"),
    ;

    companion object {
        fun of(emoji: String): QuickReaction? = entries.firstOrNull { it.emoji == emoji }
    }
}
