package com.yet1other.bit.database.event

import com.yet1other.bit.database.EventsBetween
import com.yet1other.bit.database.event.model.NewPrivateEvent
import com.yet1other.bit.database.message.model.MessagePlace
import kotlinx.coroutines.flow.Flow

/** The lines of a private chat that are no messages (PrivateEvent.sq). Places are those among its messages. */
interface PrivateEventDao {
    /**
     * In the chat with [peerId], which moves up as with a message, and comes back from the archive as with one. False:
     * there is no such chat.
     */
    suspend fun add(peerId: ByteArray, event: NewPrivateEvent): Boolean

    /** Now, and after each write to an event of any chat. */
    fun changes(): Flow<Unit>

    suspend fun placeOf(chatId: Long, eventId: ByteArray): MessagePlace?

    /** The [count] events nearest to [place], the nearest first; [place] itself is not one. */
    suspend fun before(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun after(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    /** By time, both ends in. */
    suspend fun between(chatId: Long, fromMs: Long, toMs: Long): List<EventsBetween>

    /** How many there were. */
    suspend fun clear(chatId: Long): Int
}
