package com.yet1other.bit.database.storage.model

/** [bytes] of the private chat [chatId], and how many [items] of each kind have theirs. */
class ChatContent(val chatId: Long, val bytes: Long, val items: Map<String, Int>)
