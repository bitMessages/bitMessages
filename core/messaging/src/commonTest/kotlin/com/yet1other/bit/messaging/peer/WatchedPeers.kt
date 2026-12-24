package com.yet1other.bit.messaging.peer

import com.yet1other.bit.database.peer.AnnounceWrite
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.database.peer.PeerDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** The real [PeerDao]: notes every write that was asked for, and can hold or fail them. */
internal class WatchedPeers(private val real: PeerDao) : PeerDao by real {
    /** "name" or "name seen", in order. */
    val writes = mutableListOf<String>()

    /** While set, a write waits for it before it reaches the database. */
    var hold: CompletableDeferred<Unit>? = null
    var fail = false

    /** How often [ids] was read, and how many of the next reads fail. */
    var reads = 0
    var failReads = 0

    override fun ids(): Flow<List<ByteArray>> = flow {
        reads++
        if (failReads > 0) {
            failReads--
            throw Exception("[SQLITE_BUSY]")
        }
        emitAll(real.ids())
    }

    override suspend fun setAnnounced(announced: AnnouncedPeer): AnnounceWrite {
        before(announced.nickname)
        return real.setAnnounced(announced)
    }

    override suspend fun setSeen(announced: AnnouncedPeer, seenAtMs: Long): AnnounceWrite {
        before("${announced.nickname} seen")
        return real.setSeen(announced, seenAtMs)
    }

    private suspend fun before(what: String) {
        writes += what
        // An Error: the writer keeps going after an Exception.
        if (writes.size > 5_000) throw AssertionError("writes in a circle")
        hold?.await()
        if (fail) error("disk full")
    }
}
