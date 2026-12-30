package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.awaitAsOne
import com.yet1other.bit.database.ChatById
import com.yet1other.bit.database.ChatQueries
import com.yet1other.bit.database.ChatSummaries
import kotlinx.coroutines.flow.Flow

interface ChatDao {
    /**
     * Records the peer as seen and makes sure its private chat exists (one transaction). Returns the chat id. Throws
     * [com.yet1other.bit.database.block.PeerBlocked] when there is no chat and the peer is blocked: none is made for it
     * (ADR-060).
     */
    suspend fun ensurePrivateChat(peerId: ByteArray, nowMs: Long): Long

    /**
     * A peer whose keys a handshake proved (ADR-029): the peer row with its keys and its private chat, in one
     * transaction. Of a blocked peer only the row: no chat is made or brought up (ADR-060), and null when there is
     * none.
     */
    suspend fun recordPeer(peer: ProvenPeer, nowMs: Long): Long?

    /**
     * The private chat with [peerId], made with its peer row when there is none (one transaction), because the user
     * asked for it. The peer is not marked as seen, and [chatSummaries] leaves a new chat out until it has a message or
     * [recordPeer] its peer.
     */
    suspend fun openPrivateChat(peerId: ByteArray, nowMs: Long): Long

    /**
     * The user opened a private chat: it is never swept. Writes only the first time, and nothing for a chat of another
     * kind.
     */
    suspend fun markOpened(chatId: Long)

    fun chatSummaries(): Flow<List<ChatSummaries>>

    /** Every muted private chat, also one that was only opened. */
    fun mutedSummaries(): Flow<List<ChatSummaries>>

    fun chat(chatId: Long): Flow<ChatById?>

    suspend fun peerOf(chatId: Long): ByteArray?

    /**
     * Peer ids of the private chats the user ever sent a message in. Set with the message itself
     * (`MessageDao.insertOutgoing`) and kept when messages are deleted; gone only with the chat row.
     */
    suspend fun peersUserWroteTo(): List<ByteArray>

    /** Pins or unpins private chats. An archived chat is never pinned: pinning one does nothing. */
    suspend fun setPinned(chatIds: Collection<Long>, on: Boolean)

    /**
     * Archives (and unpins) or unarchives private chats. An archived chat comes back by itself with a new message from
     * its peer unless muted, and with a message you send (`MessageDao.insertIncoming`, `insertOutgoing`).
     */
    suspend fun setArchived(chatIds: Collection<Long>, on: Boolean)

    /** Mutes or unmutes private chats. A muted chat stays archived when its peer writes. */
    suspend fun setMuted(chatIds: Collection<Long>, on: Boolean)
}

/** Inside a transaction. Asks first: every list is read again after an UPDATE, also one that changes nothing. */
internal suspend fun ChatQueries.touch(chatId: Long) {
    if (isUntouched(chatId).awaitAsOne() > 0) setTouched(chatId)
}
