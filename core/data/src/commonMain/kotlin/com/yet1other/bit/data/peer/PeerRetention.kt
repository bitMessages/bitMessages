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
     * the changes of the day between two sweeps, one at most for each, and 31 of them take more than 30 days. So neither a clock
     * that was wrong during the update nor one that jumps ends the wait early; days on which the app never ran do not count.
     */
    private suspend fun waits(nowMs: Long): Boolean {
        val stored = settings.value(WAIT_KEY).first()?.split('@') ?: return false
        val left = stored[0].toIntOrNull() ?: 0
        if (left <= 0) return false
        val today = nowMs / DAY_MS
        val last = stored.getOrNull(1)?.toLongOrNull()
        if (today == last) return true
        val now = if (last == null) left else left - 1
        settings.put(WAIT_KEY, "$now@$today")
        return now > 0
    }

    /**
     * Whether the clock moved by at most [STEADY_MS], forward or back, since the last sweep. After a jump, and at the first sweep of
     * all, `last_seen` cannot be compared with the clock, so nobody goes. The sweep after that takes the clock as it is.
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

        /** When the last sweep was, epoch ms. */
        const val LAST_KEY = "stranger_sweep_last"

        /** "days left" or "days left@day of the last sweep", days since 1970. Written first by that migration. */
        const val WAIT_KEY = "stranger_sweep_wait"
    }
}

/**
 * The peers that are never swept, whatever happened or did not happen in their chat: a key the user compared, a contact, and a
 * blocked peer, whose block would else end after 30 days. A handshake is not "verified": nearly everybody made one. The mapper
 * fills these fields from M5 on; whoever adds another mark of the user to [Peer] decides here too.
 */
internal fun Peer.staysForGood(): Boolean = verified || favorite || blocked
