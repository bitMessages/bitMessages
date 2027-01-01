package com.yet1other.bit.notifications.call

import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.notifications.notificationName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Tells about the calls that come in, for as long as [this] graph lives. Main thread, once per graph. */
fun AppGraph.announceCalls(
    presenter: CallNotificationPresenter,
    ringer: CallRinger,
    inFront: StateFlow<Boolean>,
): CallNotifier =
    CallNotifier(callRepository.call, peerRepository, inFront, presenter, ringer, MainScope()).also { it.start() }

/**
 * A call that comes in is a notification while the app is not in front, and only rings while it is: the page says the
 * rest. Either ends with the first answer, here or there. The wipe and a mesh that stops end the call, and this with
 * it.
 */
class CallNotifier
internal constructor(
    private val call: Flow<Call?>,
    private val peers: PeerRepository,
    private val inFront: StateFlow<Boolean>,
    private val presenter: CallNotificationPresenter,
    private val ringer: CallRinger,
    private val scope: CoroutineScope,
) {
    private data class Ringing(val id: Long, val peer: PeerId, val inFront: Boolean)

    internal fun start() {
        // What a process that died left there rings for nobody.
        presenter.clear()
        scope.launch {
            var before: Ringing? = null
            combine(call, inFront) { call, inFront ->
                    call?.takeIf { it.stage == CallStage.Incoming }?.let { Ringing(it.id, it.peer, inFront) }
                }
                .distinctUntilChanged()
                .collectLatest { now ->
                    before?.let { if (it.inFront) ringer.stop() else presenter.clear() }
                    before = now
                    when {
                        now == null -> Unit
                        now.inFront -> ringer.start()
                        else -> presenter.show(notificationName(peers.peer(now.peer).first().name))
                    }
                }
        }
    }

    /** The graph is gone. */
    fun end() {
        scope.cancel()
        ringer.stop()
        presenter.clear()
    }
}
