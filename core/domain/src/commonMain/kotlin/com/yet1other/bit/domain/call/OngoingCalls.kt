package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.call.OngoingCall.With
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.group.GroupCallStage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/** The one call of this phone, for whoever does not care what kind it is. */
class OngoingCalls(private val calls: CallRepository, private val groups: GroupCallRepository) {

    val call: Flow<OngoingCall?> =
        combine(calls.call, groups.call) { call, group -> call?.ongoing() ?: group?.ongoing() }.distinctUntilChanged()

    suspend fun mute(on: Boolean) {
        when (call.first()?.with) {
            is With.Person -> calls.mute(on)
            is With.Group -> groups.mute(on)
            null -> Unit
        }
    }

    /** Returns once the microphone is free for another call. */
    suspend fun leave() {
        when (call.first()?.with) {
            is With.Person -> calls.hangUp()
            is With.Group -> groups.leave()
            null -> Unit
        }
        call.first { it == null }
    }

    private fun Call.ongoing(): OngoingCall? =
        when (val stage = stage) {
            CallStage.Calling,
            CallStage.Connecting -> OngoingCall(With.Person(peer), sinceMs = null, muted)
            is CallStage.Talking -> OngoingCall(With.Person(peer), stage.sinceMs, muted)
            CallStage.Incoming,
            is CallStage.Over -> null
        }

    private fun GroupCall.ongoing(): OngoingCall? =
        when (val stage = stage) {
            GroupCallStage.Joining,
            GroupCallStage.Connecting -> OngoingCall(With.Group(chat), sinceMs = null, muted)
            is GroupCallStage.Talking -> OngoingCall(With.Group(chat), stage.sinceMs, muted, isHost = host == null)
            is GroupCallStage.Over -> null
        }
}
