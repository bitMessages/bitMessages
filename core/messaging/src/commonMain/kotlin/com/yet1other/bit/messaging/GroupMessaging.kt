package com.yet1other.bit.messaging

import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.StateFlow

/**
 * What `:core:data` uses of the groups (ADR-061). Each call returns when it is stored, also while the mesh is off, and
 * throws when the database or the key store refuses: then nothing changed. The rules are those of
 * [com.yet1other.bit.domain.group.GroupRepository].
 */
interface GroupMessaging {
    /** Who this phone can reach now, over any number of hops. */
    val reachable: StateFlow<Set<PeerId>>

    /**
     * Begins a session with each of [peers] that has none, a few at a time, so that this phone hears what their apps
     * know (it is stored with their keys). Returns when each has one or did not answer; cancelled, it begins no more.
     * Nothing while the mesh is off.
     */
    suspend fun meet(peers: Set<PeerId>)

    suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?): SendResult

    /**
     * From this phone only. An own text that no link was given yet does not go out either. How many of [ids] were
     * messages of the chat.
     */
    suspend fun delete(chatId: Long, ids: List<MessageId>): Int

    /** [avatar]: the 3 bytes of ADR-055 §3; null: nothing chosen. */
    suspend fun create(name: String, members: Set<PeerId>, avatar: Int? = null): CreateGroupResult

    suspend fun add(chatId: Long, members: Set<PeerId>): GroupChangeResult

    suspend fun remove(chatId: Long, member: PeerId): GroupChangeResult

    suspend fun rename(chatId: Long, name: String): GroupChangeResult

    /** As in [create]. */
    suspend fun setAvatar(chatId: Long, avatar: Int?): GroupChangeResult

    suspend fun join(chatId: Long): Boolean

    /** Declines an invitation, leaves a group, or clears away one this phone was taken out of. */
    suspend fun leave(chatId: Long)
}
