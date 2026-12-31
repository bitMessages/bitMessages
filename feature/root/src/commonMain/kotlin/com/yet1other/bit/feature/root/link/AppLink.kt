package com.yet1other.bit.feature.root.link

import com.yet1other.bit.domain.chat.model.ChatId

/**
 * A place in the app that something outside the component tree can ask for (ADR-057): today a tap on a notification.
 * The platform parses it; the tree gets this, never a URL.
 */
sealed interface AppLink {
    val url: String

    /** `bitmessage://chat/<id>`. The id is of this phone's database, so the link means nothing on another phone. */
    data class Chat(val id: ChatId) : AppLink {
        override val url: String
            get() = "$CHAT${id.value}"
    }

    companion object {
        private const val CHAT = "bitmessage://chat/"

        /** Null for anything that is not exactly such a link, the debug links included. */
        fun parse(url: String): AppLink? {
            if (!url.startsWith(CHAT)) return null
            val id = url.removePrefix(CHAT)
            // toLongOrNull takes a sign; an id has none.
            if (id.any { it !in '0'..'9' }) return null
            return id.toLongOrNull()?.takeIf { it > 0 }?.let { Chat(ChatId(it)) }
        }
    }
}
