package com.yet1other.bit.feature.chat.sheet.forward

/**
 * How a Forward ended: [asked] copies (messages times chats), of which [stored] are in Saved messages or in the Outbox,
 * over [chats] chats.
 */
data class ForwardResult(val chats: Int, val asked: Int, val stored: Int, val toSavedOnly: Boolean)
