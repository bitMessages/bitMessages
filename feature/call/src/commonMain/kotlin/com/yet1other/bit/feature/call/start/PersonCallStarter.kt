package com.yet1other.bit.feature.call.start

import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.question.CallQuestion
import kotlinx.coroutines.flow.first

/** Rings at [peer]. */
internal class PersonCallStarter(
    private val calls: CallRepository,
    private val peers: PeerRepository,
    private val peer: PeerId,
) : CallStarter {
    override val with = OngoingCall.With.Person(peer)

    override suspend fun reason(): CallQuestion? =
        when (calls.around.first().reach(peer)) {
            // A build without calls has no button for them.
            CallReach.Off,
            CallReach.Ready -> null
            CallReach.NotInRange -> CallQuestion.NotInRange(name())
            CallReach.MeshOff -> CallQuestion.MeshOff
            CallReach.TheyCannot -> CallQuestion.NeedsUpdate(name())
            CallReach.ThisPhoneCannot -> CallQuestion.PhoneCannot
        }

    private suspend fun name() = peers.peer(peer).first().name

    override suspend fun joins(): Boolean = false

    override suspend fun question(): CallQuestion? = null

    override suspend fun start(): Boolean = calls.call(peer)
}
