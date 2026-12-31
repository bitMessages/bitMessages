package com.yet1other.bit.database.live

import com.yet1other.bit.database.LiveDetails
import com.yet1other.bit.database.LiveEntries
import com.yet1other.bit.database.NotSent
import kotlinx.coroutines.flow.Flow

/** The Live area history: the `live_message` rows. */
interface LiveDao {
    /** The LIVE chat's id; the row is made on first use. */
    suspend fun ensureChat(nowMs: Long): Long

    /** True when [chatId] is the LIVE chat. */
    suspend fun isLiveChat(chatId: Long): Boolean

    /** The message with this id; null for a system line and for an id of another chat. */
    suspend fun details(messageId: ByteArray): LiveDetails?

    /**
     * Oldest first, without what a blocked peer wrote or did; emits again after every change, also one of any peer or
     * chat.
     */
    fun entries(): Flow<List<LiveEntries>>

    /**
     * Makes the LIVE chat if needed, then the row, and marks the id seen at [seenAtMs]. False for an id seen before
     * (even if its row was deleted since) and for one of a blocked peer: nothing is written.
     */
    suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean

    /** Your own message with this id if no phone took it; null for every other. */
    suspend fun notSent(messageId: ByteArray): NotSent?

    /**
     * [entry], your message that was [notSent], went out: it is sent now and has the time of [entry]. It is written
     * anew if the history was cleared meanwhile, as others have it. Works for an id seen before.
     */
    suspend fun markSent(entry: NewLiveEntry)

    /** Forgets the seen ids older than [cutMs]; the history rows are not touched. */
    suspend fun forgetSeenBefore(cutMs: Long)

    /** Deletes the rows that sort before [cutMs]. */
    suspend fun deleteBefore(cutMs: Long)

    /** Deletes all but your messages that no phone took ([LiveStatus.NOT_SENT]). */
    suspend fun clearHistory()
}
