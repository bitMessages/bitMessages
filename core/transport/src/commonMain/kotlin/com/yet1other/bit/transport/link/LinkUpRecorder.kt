package com.yet1other.bit.transport.link

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.LinkUpPhase
import com.yet1other.bit.transport.radio.RadioDeviceRef
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Watches the transitions of the link reducer and publishes them as [LinkUpEvent]s. It changes nothing. */
internal class LinkUpRecorder(private val clock: MonotonicClock) {
    private val flow = MutableSharedFlow<LinkUpEvent>(replay = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: Flow<LinkUpEvent> = flow.asSharedFlow()

    /** First advertisement of each device since its own last link loss or failed connect; a connect uses it up. */
    private val firstSeen = HashMap<RadioDeviceRef.Remote, Long>()

    fun recording(reducer: Reducer<LinkManagerState, LinkEvent, LinkEffect>) =
        Reducer<LinkManagerState, LinkEvent, LinkEffect> { state, event ->
            reducer.reduce(state, event).also { observe(state, event, it.state) }
        }

    private fun observe(before: LinkManagerState, event: LinkEvent, after: LinkManagerState) {
        when (event) {
            is LinkEvent.Advertised -> firstSeen.getOrPut(event.ref) { event.atMs }
            is LinkEvent.Discovered -> firstSeen.getOrPut(event.ref) { event.nowMs }
            else -> Unit
        }
        before.links.values.filter { it.id !in after.links }.forEach { forget(it, after) }
        if (!after.adapterOn) firstSeen.clear()
        for (link in after.links.values) {
            if (before.links[link.id]?.phase == link.phase) continue
            when (link.phase) {
                LinkPhase.Connecting -> {
                    // Absent when the reconnect after a backoff used a sighting from before the loss.
                    firstSeen.remove(link.ref)?.let { emit(link, LinkUpPhase.AdvertisementSeen, it) }
                    emit(link, LinkUpPhase.ConnectStarted, clock.nowMs())
                }
                LinkPhase.Hello -> emit(link, LinkUpPhase.GattReady, gattReadyAt(event) ?: clock.nowMs())
                LinkPhase.Ready -> emit(link, LinkUpPhase.Ready, clock.nowMs())
                LinkPhase.GattSetup,
                LinkPhase.Closing -> Unit
            }
        }
    }

    /** A peripheral link has no advertising address of its own: the neighbor's known ones are forgotten with it. */
    private fun forget(lost: Link, state: LinkManagerState) {
        firstSeen.remove(lost.ref)
        if (lost.neighbor != null) firstSeen.keys.removeAll { state.knownPeer[it] == lost.neighbor }
    }

    private fun gattReadyAt(event: LinkEvent): Long? =
        when (event) {
            is LinkEvent.CentralReady -> event.atMs
            is LinkEvent.PeripheralReady -> event.atMs
            else -> null
        }

    private fun emit(link: Link, phase: LinkUpPhase, atMs: Long) {
        flow.tryEmit(LinkUpEvent(link.id, phase, link.role, atMs))
    }
}
