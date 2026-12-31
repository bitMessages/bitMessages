package com.yet1other.bit.messaging

import com.yet1other.bit.database.MessagesBetween
import com.yet1other.bit.database.ReactionsBetween
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.message.model.MessagePlace

/** Every message of [chat] in display order, by the query of an open chat. */
internal suspend fun DatabaseDaos.messagesOf(chat: Long): List<MessagesBetween> =
    history.between(chat, MessagePlace.FIRST, MessagePlace.LAST)

internal suspend fun DatabaseDaos.reactionsOf(chat: Long): List<ReactionsBetween> =
    history.reactions(chat, MessagePlace.FIRST, MessagePlace.LAST)

/** What a chat with its end on the screen marks read. Null: nothing from the peer. */
internal suspend fun DatabaseDaos.lastOfPeer(chat: Long): ByteArray? =
    messagesOf(chat).lastOrNull { it.mine != true }?.message_id

/** The whole of [chat] was on the screen, stored only: nobody is told. */
internal suspend fun DatabaseDaos.readAll(chat: Long) {
    lastOfPeer(chat)?.let { messages.markReadUpTo(chat, it, tellPeer = true, nowMs = 1) }
}
