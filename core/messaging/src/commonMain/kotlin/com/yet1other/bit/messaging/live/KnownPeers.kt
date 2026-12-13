package com.yet1other.bit.messaging.live

import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The peers the user has a relationship with (`AnnounceGate.isKnownPeer`, Ruslan's rule), mirrored in memory: the
 * mesh asks on its own coroutine. Today the only source is a private chat where the user sent a message
 * (a mark on the chat, so it stays when the messages are deleted). A contact
 * the user added and a key the user verified have no storage yet (M5); they join here. Never a source: a `peer` row or
 * a chat row (every session makes both), an announce, an incoming message.
 */
internal class KnownPeers(private val chats: ChatDao) {
    private val peers = MutableStateFlow<Set<PeerId>>(emptySet())

    operator fun contains(peer: PeerId): Boolean = peer in peers.value

    /** The user just sent [peer] a message. */
    fun sentTo(peer: PeerId) {
        if (peer !in peers.value) peers.update { it + peer }
    }

    /** Reads the stored marks, once per run. */
    suspend fun load() {
        chats.peersUserWroteTo().forEach { sentTo(PeerId.of(it)) }
    }
}
