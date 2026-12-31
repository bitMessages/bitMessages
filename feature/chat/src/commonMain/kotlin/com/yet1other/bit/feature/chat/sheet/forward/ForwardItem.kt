package com.yet1other.bit.feature.chat.sheet.forward

import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.saved.SavedItem

/** What goes to each chat, one after another. [count]: how many messages of the source it is. */
internal sealed interface ForwardItem {
    val count: Int

    data class Text(val item: SavedItem) : ForwardItem {
        override val count: Int
            get() = 1

        override fun toString(): String = "Text"
    }

    /** One photo, or those of an album; an album stays one. */
    class Photos(val messages: List<ChatMessage>, val caption: String) : ForwardItem {
        override val count: Int
            get() = messages.size
    }
}
