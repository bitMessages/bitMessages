package com.yet1other.bit.messaging.runtime

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkRole
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.LinkUpPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The phases of a recovery, for the device tests and the simulations (no identifiers, architecture §9.2): a link drop
 * detected, a link Ready again, a Noise session Established or gone, the first resend of a message, and the steps of
 * every link that comes up (from `LinkManager.linkUps`, with the role and the local link id). Bounded; times are the
 * monotonic clock in ms.
 *
 * Kept in time order: a link step comes with its own time, and AdvertisementSeen is published only with the
 * ConnectStarted it led to, after entries that happened later. An entry goes in after every entry with the same or an
 * earlier time, so entries of one time keep the order in which they were recorded.
 */
class Timeline(private val clock: MonotonicClock, private val capacity: Int = 300) {
    /**
     * [Mark]: a device-test disruption starts now (debug tools). [AdvertisementSeen], [ConnectStarted], [GattReady] and
     * [LinkReady] are the `LinkUpPhase`s of one link ([LinkReady]: LINK_HELLO exchanged).
     */
    enum class Phase {
        Mark,
        LinkDown,
        LinkUp,
        SessionDown,
        SessionUp,
        Resend,
        AdvertisementSeen,
        ConnectStarted,
        GattReady,
        LinkReady,
    }

    /**
     * One line, stable (the device-test reports parse it): `<atMs>:<Phase>`, and for a link step
     * `<atMs>:<Phase>/<Central|Peripheral>/L<link id>`. The link id is the local counter, never on the wire.
     */
    data class Entry(val atMs: Long, val phase: Phase, val role: LinkRole? = null, val link: LinkId? = null) {
        override fun toString() = if (link == null) "$atMs:$phase" else "$atMs:$phase/$role/L${link.value}"
    }

    private val entries = MutableStateFlow(emptyList<Entry>())

    /** [phase] happens now. */
    fun record(phase: Phase) = insert(Entry(clock.nowMs(), phase))

    /** A link step, at the time it happened (not the time it was collected). */
    fun record(step: LinkUpEvent) = insert(Entry(step.atMs, step.phase.toPhase(), step.role, step.link))

    /** In time order, oldest first. */
    fun snapshot(): List<Entry> = entries.value

    private fun insert(entry: Entry) {
        entries.update { list ->
            val at = list.indexOfLast { it.atMs <= entry.atMs } + 1
            (list.subList(0, at) + entry + list.subList(at, list.size)).takeLast(capacity)
        }
    }

    private fun LinkUpPhase.toPhase() =
        when (this) {
            LinkUpPhase.AdvertisementSeen -> Phase.AdvertisementSeen
            LinkUpPhase.ConnectStarted -> Phase.ConnectStarted
            LinkUpPhase.GattReady -> Phase.GattReady
            LinkUpPhase.Ready -> Phase.LinkReady
        }
}
