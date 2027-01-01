package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.call.OngoingCall.With
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The one call of this phone, for whoever does not care what kind it is. */
class OngoingCalls(
    private val calls: CallRepository,
    private val groups: GroupCallRepository,
    private val live: LiveCallRepository,
) {

    val call: Flow<OngoingCall?> =
        combine(calls.call, groups.call, live.call) { call, group, live ->
                call?.ongoing() ?: group?.ongoing() ?: live?.ongoing()
            }
            .distinctUntilChanged()

    /** Only the calls that go on while the app is not in front. Live is silent then, as its texts are. */
    val callInBackground: Flow<OngoingCall?> = call.map { call -> call.takeUnless { it?.with == With.Live } }

    suspend fun mute(on: Boolean) {
        when (call.first()?.with) {
            is With.Person -> calls.mute(on)
            is With.Group -> groups.mute(on)
            // The microphone is on only for a turn.
            With.Live -> if (on) live.stop()
            null -> Unit
        }
    }

    /** Returns once the microphone is free for another call. */
    suspend fun leave() {
        when (call.first()?.with) {
            is With.Person -> calls.hangUp()
            is With.Group -> groups.leave()
            With.Live -> live.leave()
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

    private fun LiveCall.ongoing(): OngoingCall? =
        if (end == null) OngoingCall(With.Live, sinceMs, muted = false) else null
}
