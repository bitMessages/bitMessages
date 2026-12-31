package com.yet1other.bit.ui.screens.chat.main

import com.yet1other.bit.feature.chat.main.ChatComponent.Item

/**
 * Notices the messages you send while the chat is open. What is there as the chat opens, what is loaded at either edge
 * and what the other person writes do not count, and neither does an older message of yours that is the newest again
 * after a delete.
 */
internal class SentMessages {
    private var following = false
    private var newest: String? = null

    /** True when [items] hold a new message of yours at the end. [atEnd]: they are loaded and reach the chat's end. */
    fun follow(items: List<Item>, atEnd: Boolean): Boolean {
        val before = newest
        val followed = following
        following = atEnd
        newest = items.lastOrNull { it is Item.Message }?.id
        if (!followed || !atEnd || newest == before) return false
        var sent = false
        for (item in items.asReversed()) {
            if (item !is Item.Message) continue
            if (item.id == before) return sent
            sent = sent || item.mine
        }
        // Without the message that was the newest there is no telling what is new, unless there was none.
        return sent && before == null
    }
}
