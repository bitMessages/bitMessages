package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.PowerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The [PeerDirectory] of the mesh (M3 step 3.4): neighbors from the Ready links, everyone else from the verified
 * broadcasts that other phones relayed to us.
 *
 * - A link makes a peer Nearby at once, and a peer out of range is back at its first broadcast. Every other change is
 *   shown only once it held for [HOLD_MS], so a link that comes back or one packet over a detour changes nothing.
 * - The distance is the shortest of the last [RECENT_MS]: the first copy of a packet can come over a longer path.
 * - Out of range: nothing heard for [SILENT_MS], or no link of our own at all (then there is no path to anyone).
 *
 * At most [capacity] peers. A full directory forgets the peer that is out of range the longest; with none, it refuses a
 * new stranger, so a flood of throwaway names does not push out a peer that was here. A neighbor and a peer the user
 * knows ([known], any thread) always find a place: the newest stranger goes.
 *
 * The hop count and the neighbor's name are not authenticated, so nothing here is proof of anything. [scope] must run
 * one coroutine at a time, as the router's. Create it before the links come up.
 */
class MeshPeerDirectory(
    mesh: MeshRouter,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val wall: WallClock,
    private val capacity: Int = MAX_PEERS,
    private val known: (PeerId) -> Boolean = { false },
) : PeerDirectory {

    private class Entry {
        var near = false

        /** When a broadcast last came over 1..7 relays (the index). */
        val heardOver = LongArray(8) { NEVER }
        var heardAt = NEVER
        var lastSeenMs = 0L
        var shown: Reachability? = null

        /** The change that waits, and since when. */
        var next: Reachability? = null
        var nextSince = 0L
    }

    private val entries = LinkedHashMap<PeerId, Entry>() // first seen first
    private var linked = false
    private var timer: Job? = null
    private var timerAt = Long.MAX_VALUE
    private val mutableReachability = MutableStateFlow<Map<PeerId, Reachability>>(emptyMap())
    override val reachability: StateFlow<Map<PeerId, Reachability>> = mutableReachability.asStateFlow()

    init {
        // Subscribed when the constructor returns, so no broadcast is missed.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { mesh.broadcasts.collect { onBroadcast(it) } }
        scope.launch { mesh.neighborLinks.collect { onNeighbors(it.keys) } }
    }

    private fun onBroadcast(broadcast: ReceivedBroadcast) {
        val entry = entries[broadcast.sender] ?: newEntry(broadcast.sender, near = false) ?: return
        val now = heard(entry)
        // 0 without a link to the sender: its link just went, or a relay did not count itself. At least one relay then.
        if (broadcast.hops > 0 || !entry.near) entry.heardOver[broadcast.hops.coerceIn(1, 7)] = now
        update(listOf(entry), now)
    }

    private fun onNeighbors(neighbors: Set<PeerId>) {
        linked = neighbors.isNotEmpty()
        for (peer in neighbors) if (peer !in entries) newEntry(peer, near = true)
        for ((peer, entry) in entries) {
            val near = peer in neighbors
            if (near || entry.near) heard(entry) // until now, if its link just went
            entry.near = near
        }
        update(entries.values, clock.nowMs())
    }

    private fun heard(entry: Entry): Long {
        val now = clock.nowMs()
        entry.heardAt = now
        entry.lastSeenMs = wall.nowEpochMs()
        return now
    }

    private fun newEntry(peer: PeerId, near: Boolean): Entry? {
        if (entries.size >= capacity) {
            val victim =
                entries.entries
                    .filter { it.value.shown is Reachability.OutOfRange && !known(it.key) }
                    .minByOrNull { it.value.heardAt }
                    ?: if (near || known(peer)) entries.entries.lastOrNull { !it.value.near && !known(it.key) }
                    else null
            if (victim == null && !near) return null
            victim?.key?.let(entries::remove)
        }
        return Entry().also {
            it.near = near
            entries[peer] = it
        } // near now, so the next new one does not push it out
    }

    /** Shows what changed in [changed] and sets the timer for what waits. */
    private fun update(changed: Collection<Entry>, now: Long) {
        var new = false
        var wakeAt = Long.MAX_VALUE
        for (entry in changed) {
            new = show(entry, now) || new
            wakeAt = minOf(wakeAt, wakeAt(entry))
        }
        if (new) mutableReachability.value = entries.mapValues { it.value.shown!! }
        if (wakeAt < timerAt) {
            timer?.cancel()
            timerAt = wakeAt
            timer = scope.launch {
                delay(wakeAt - now)
                timerAt = Long.MAX_VALUE
                update(entries.values, clock.nowMs())
            }
        }
    }

    /** True if [entry] shows something else now. */
    private fun show(entry: Entry, now: Long): Boolean {
        val shown = entry.shown
        val current = reachabilityOf(entry, now)
        if (current == shown || current is Reachability.OutOfRange && shown is Reachability.OutOfRange) {
            entry.next = null
            return false
        }
        val atOnce =
            shown == null || shown is Reachability.OutOfRange || current is Reachability.Nearby || isSilent(entry, now)
        if (!atOnce) {
            if (current != entry.next) {
                entry.next = current
                entry.nextSince = now
            }
            if (now - entry.nextSince < HOLD_MS) return false
        }
        entry.next = null
        entry.shown = current
        return true
    }

    private fun reachabilityOf(entry: Entry, now: Long): Reachability {
        if (entry.near) return Reachability.Nearby
        if (!linked || isSilent(entry, now)) return Reachability.OutOfRange(entry.lastSeenMs)
        val latest = entry.heardOver.max()
        if (latest == NEVER || now - latest >= SILENT_MS) return Reachability.ViaHops(1)
        return Reachability.ViaHops(entry.heardOver.indexOfFirst { it != NEVER && latest - it <= RECENT_MS })
    }

    private fun isSilent(entry: Entry, now: Long) = !entry.near && now - entry.heardAt >= SILENT_MS

    /** When [entry] changes if nothing more is heard. */
    private fun wakeAt(entry: Entry): Long =
        when {
            entry.next != null -> minOf(entry.nextSince + HOLD_MS, entry.heardAt + SILENT_MS)
            entry.near || entry.shown is Reachability.OutOfRange -> Long.MAX_VALUE
            else -> entry.heardAt + SILENT_MS
        }

    companion object {
        const val MAX_PEERS = 1_024

        /** The 10 s rule of the app's design: a changed distance is shown only after it held this long. */
        const val HOLD_MS = 10_000L

        /**
         * Three normal announce intervals. A phone that announces less often is judged by its latest announce alone.
         */
        const val RECENT_MS = 3 * AnnounceTiming.ANNOUNCE_INTERVAL_MS

        /** Three announce intervals of the slowest battery profile. */
        const val SILENT_MS = 3 * PowerProfile.SLOWEST_ANNOUNCE_INTERVAL_MS

        private const val NEVER = Long.MIN_VALUE
    }
}
