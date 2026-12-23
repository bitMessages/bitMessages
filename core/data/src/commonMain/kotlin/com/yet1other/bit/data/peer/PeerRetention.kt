package com.yet1other.bit.data.peer

import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.transport.PeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.first

/**
 * Strangers go (ADR-055 §7.6). Every session stores a peer and a chat, so without this everybody who was ever near would stay.
 * A peer goes with its chat [KEEP_MS] after it was last seen, when the user never touched that chat (`chat.touched`), it is not
 * [Messaging.connected], and it does not [staysForGood]. Who comes back later is new.
 */
@Inject
internal class PeerRetention(
    private val peers: PeerDao,
    private val messaging: Messaging,
    private val settings: SettingDao,
) {
    suspend fun sweep(nowMs: Long, stays: (Peer) -> Boolean = Peer::staysForGood): Int {
        val steady = steady(nowMs)
        if (waits(nowMs) || !steady) return 0
        // A session made from now on marks its peer as seen, so the DAO's transaction does not take that one either.
        val connected = messaging.connected
        return peers.deleteUntouched(seenBeforeMs = nowMs - KEEP_MS) { row ->
            val id = PeerId.of(row.peer_id)
            id in connected || stays(row.toDomain(id.toDomain()))
        }
    }

    /**
     * After the update that brought `chat.touched` nobody goes for 30 days: strangers from before have an old `last_seen`. It counts
     * the sweeps on a later day than the last one counted, so days on which the app never ran do not count. A clock that went back
     * counts nothing; when it is more than [STEADY_MS] behind the last day counted, that day was wrong, and the wait starts anew.
     * Only a clock that jumps ahead again and again, and never back, could end it early.
     */
    private suspend fun waits(nowMs: Long): Boolean {
        val stored = settings.value(WAIT_KEY).first() ?: return false
        val (left, last) = waitOf(stored)
        if (left == 0) return false
        val today = nowMs / DAY_MS
        if (last != null && today in last - STEADY_MS / DAY_MS..last) return true
        val now = if (last == null) left else if (today > last) left - 1 else WAIT_DAYS
        settings.put(WAIT_KEY, "$now@$today")
        return now > 0
    }

    /** The days left and the last day counted. What cannot be read is a wait from the start, never one that is over. */
    private fun waitOf(stored: String): Pair<Int, Long?> {
        val left = stored.substringBefore('@').toIntOrNull()?.takeIf { it in 0..WAIT_DAYS }
        val last = stored.substringAfter('@', "").toLongOrNull()
        return if (left == null || last == null) WAIT_DAYS to null else left to last
    }

    /**
     * Whether the clock moved by at most [STEADY_MS], forward or back, since the last sweep. After a jump, and at the first sweep of
     * all or when the stored time cannot be read, `last_seen` cannot be compared with the clock, so nobody goes. The sweep after that takes the clock as it is.
     */
    private suspend fun steady(nowMs: Long): Boolean {
        val last = settings.value(LAST_KEY).first()?.toLongOrNull()
        settings.put(LAST_KEY, nowMs.toString())
        return last != null && last in nowMs - STEADY_MS..nowMs + STEADY_MS
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        const val KEEP_MS = 30 * DAY_MS
        const val STEADY_MS = 2 * DAY_MS

        /** 31 changes of the day take more than 30 days. */
        private const val WAIT_DAYS = 31

        /** When the last sweep was, epoch ms. */
        const val LAST_KEY = "stranger_sweep_last"

        /** "days left" or "days left@the last day counted", days since 1970. Written first by that migration. */
        const val WAIT_KEY = "stranger_sweep_wait"
    }
}

/**
 * The peers that are never swept, whatever happened or did not happen in their chat: a key the user compared, a contact, and a
 * blocked peer, whose block would else end after 30 days. A handshake is not "verified": nearly everybody made one. The mapper
 * fills these fields from M5 on; whoever adds another mark of the user to [Peer] decides here too.
 */
internal fun Peer.staysForGood(): Boolean = verified || favorite || blocked
