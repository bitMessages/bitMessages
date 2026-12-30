package com.yet1other.bit.database.message

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.MessagesBetween
import com.yet1other.bit.database.ReactionsBetween
import com.yet1other.bit.database.message.model.MessagePlace
import kotlinx.coroutines.Dispatchers

private fun AppDatabase.dispatchers() = AppDispatchers(io = Dispatchers.Unconfined)

/** Every message of [chat] in display order, by the query of an open chat. */
internal suspend fun AppDatabase.messagesOf(chat: Long): List<MessagesBetween> =
    DefaultHistoryDao(this, dispatchers()).between(chat, MessagePlace.FIRST, MessagePlace.LAST)

internal suspend fun AppDatabase.reactionsOf(chat: Long): List<ReactionsBetween> =
    DefaultHistoryDao(this, dispatchers()).reactions(chat, MessagePlace.FIRST, MessagePlace.LAST)

/** The whole of [chat] was on the screen. */
internal suspend fun AppDatabase.readAll(chat: Long, tellPeer: Boolean = true): ByteArray? =
    messagesOf(chat)
        .lastOrNull { it.mine != true }
        ?.let { DefaultMessageDao(this, dispatchers()).markReadUpTo(chat, it.message_id, tellPeer, nowMs = 1) }
