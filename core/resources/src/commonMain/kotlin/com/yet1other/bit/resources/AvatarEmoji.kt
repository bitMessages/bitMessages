package com.yet1other.bit.resources

/**
 * The emoji of the generated avatars (ADR-055 §8), drawn with the system font. The index travels in ANNOUNCE, so this
 * table is part of the protocol: an emoji never moves, goes or turns into another one, and new ones come at the end.
 */
object AvatarEmoji {
    val all: List<String> =
        listOf(
            "😀",
            "😎",
            "🤓",
            "🥳",
            "😺",
            "🦊",
            "🐻",
            "🐼",
            "🐨",
            "🐯", // 0-9
            "🦁",
            "🐸",
            "🐵",
            "🐧",
            "🦉",
            "🐙",
            "🦋",
            "🐝",
            "🐢",
            "🦖", // 10-19
            "🐳",
            "🐬",
            "🦄",
            "🐲",
            "🌵",
            "🌲",
            "🍀",
            "🌻",
            "🌸",
            "🍄", // 20-29
            "🌙",
            "⭐",
            "🌈",
            "🔥",
            "❄️",
            "🌊",
            "⛰️",
            "🌋",
            "🍉",
            "🍋", // 30-39
            "🍒",
            "🥑",
            "🍕",
            "🍩",
            "🧁",
            "☕",
            "🚀",
            "🛸",
            "⚓",
            "🎈", // 40-49
            "🎧",
            "🎸",
            "🎲",
            "🧩",
            "🔭",
            "💡",
            "🔑",
            "🧭",
            "📡",
            "🛰️", // 50-59
            "🎯",
            "🪁",
            "👾",
            "🤖",
            "🐶",
            "🐰",
            "🐹",
            "🦔",
            "🦩",
            "🦜", // 60-69
            "🐞",
            "🦀",
            "🌴",
            "🌷",
            "🍓",
            "🍑",
            "🥨",
            "🎨",
            "🪐",
            "🏕️", // 70-79
        )
}
