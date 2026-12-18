package com.yet1other.bit.messaging.runtime

import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.mesh.ReceivedBroadcast
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The nickname of each peer's newest verified ANNOUNCE, written to its `peer` row so that private chats show it. The
 * router delivers an announce only when its keys name the sender and its sequence is newer than the one it kept
 * (ADR-033), so the last one heard is the newest. Only a peer that has a row is changed: an announce alone never adds
 * a peer. A peer whose row comes later (its session, or a chat opened from the Live area) gets the nickname then
 * ([recorded]).
 *
 * [heard] runs on the router's broadcasts and never waits for the database: the writes go through one writer, in
 * order. The memory keeps the last [MAX_PEERS] peers heard, since anyone in range can announce.
 */
internal class PeerNicknames(private val chats: ChatDao) {
    private val lock = Mutex()
    private val latest = LinkedHashMap<PeerId, String>()
    private val writes = Channel<Pair<PeerId, String>>(Channel.UNLIMITED)

    /** Writes until [scope] ends. */
    fun start(scope: CoroutineScope) {
        scope.launch {
            for ((peer, nickname) in writes) chats.setNickname(peer.toBytes(), nickname)
        }
    }

    suspend fun heard(broadcast: ReceivedBroadcast) {
        val announce = (broadcast as? ReceivedBroadcast.AnnounceReceived)?.announce ?: return
        val peer = broadcast.sender
        val changed = lock.withLock {
            val before = latest.remove(peer)
            latest[peer] = announce.nickname
            if (latest.size > MAX_PEERS) latest.remove(latest.keys.first())
            before != announce.nickname
        }
        if (changed) writes.trySend(peer to announce.nickname)
    }

    /** [peer] has a row now: it gets the nickname heard before, if any. */
    suspend fun recorded(peer: PeerId) {
        val nickname = lock.withLock { latest[peer] } ?: return
        writes.trySend(peer to nickname)
    }

    companion object {
        const val MAX_PEERS = 512
    }
}
