package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.block.refuseBlocked
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing

/** What every kind of message does to the rows of its chat. Each function runs inside a transaction of a DAO. */
internal class MessageRows(private val database: AppDatabase) {
    private val messages = database.messageQueries
    private val chats = database.chatQueries
    private val outbox = database.outboxQueries
    private val deleted = database.deletedMessageQueries

    /** The row of an own message; returns its sender sequence. Throws for a blocked recipient. */
    suspend fun insertOwn(message: NewOutgoing): Long {
        database.refuseBlocked(message.recipient)
        val seq = messages.nextOwnSeq().awaitAsOne()
        messages.insertOutgoing(
            message_id = message.messageId,
            chat_id = message.chatId,
            sender_seq = seq,
            sent_at = message.nowMs,
            sort_key = message.nowMs,
            body = message.body,
            status = message.status,
            reply_to = message.replyTo,
        )
        return seq
    }

    /**
     * The chat after an own message: up in the list, out of the archive, and its peer is somebody this user wrote to.
     */
    suspend fun wrote(message: NewOutgoing) {
        chats.touchChat(message.nowMs, message.chatId)
        chats.setUserWrote(message.chatId)
        chats.unarchiveForOwnMessage(message.chatId)
    }

    /**
     * A peer's message, with its ack owed: of [ack], the id its sender's Outbox has it under. False when it is here
     * already or was deleted. Throws for a blocked sender.
     */
    suspend fun incoming(
        message: NewIncoming,
        sortKey: (previousMax: Long?) -> Long,
        ack: ByteArray = message.messageId,
    ): Boolean {
        database.refuseBlocked(message.sender)
        outbox.insertPendingAck(ack, message.sender, message.receivedAtMs)
        if (messages.countById(message.messageId).awaitAsOne() > 0) return false
        // Deleted by its sender before it got here, or deleted here and resent: acked, not shown.
        if (deleted.countTombstones(message.messageId, message.sender).awaitAsOne() > 0) return false
        val previous =
            messages.maxSortKeyBefore(message.chatId, message.sender, message.senderSeq).awaitAsOneOrNull()?.max_key
        val key = sortKey(previous)
        messages.insertIncoming(
            message_id = message.messageId,
            chat_id = message.chatId,
            sender = message.sender,
            sender_seq = message.senderSeq,
            sent_at = message.sentAtMs,
            received_at = message.receivedAtMs,
            sort_key = key,
            body = message.body,
            hops = message.hops.toLong(),
            reply_to = message.replyTo,
        )
        chats.touchChat(key, message.chatId)
        // A new message from the peer, not a duplicate (returned above): back to Chats unless muted.
        chats.unarchiveForPeerMessage(message.chatId)
        return true
    }
}
