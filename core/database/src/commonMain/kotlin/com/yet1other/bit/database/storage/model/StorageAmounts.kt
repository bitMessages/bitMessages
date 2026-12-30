package com.yet1other.bit.database.storage.model

/**
 * [contents], and what the database and its log take without them ([other]). [chats]: those with content, the largest
 * first; without Saved messages.
 */
class StorageAmounts(val contents: List<ContentAmount>, val other: Long, val chats: List<ChatContent>)
