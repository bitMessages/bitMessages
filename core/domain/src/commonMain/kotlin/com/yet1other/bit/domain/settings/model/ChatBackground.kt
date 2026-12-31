package com.yet1other.bit.domain.settings.model

/**
 * C21 Chat backgrounds: drawn under the message list of every chat, from the theme's colours. [Gradient] until one is
 * chosen; [None] is a choice of its own. Stored by name.
 */
enum class ChatBackground {
    None,
    Gradient,
    Ridges,
    Flow,
    Aurora,
    Terrain,
    Doodles,
    Mesh,
    Signals,
}
