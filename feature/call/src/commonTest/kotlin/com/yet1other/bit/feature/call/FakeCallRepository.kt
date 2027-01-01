package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow

/** One phone with its calls: it does what it is told at once. */
internal class FakeCallRepository : CallRepository {
    override val around = MutableStateFlow(CallsAround(CallSupport.Yes, meshOn = true, near = mapOf(SAM to true)))
    override val call = MutableStateFlow<Call?>(null)
    override val loudness = MutableStateFlow(0f)
    val asked = mutableListOf<String>()

    fun set(peer: PeerId, stage: CallStage, id: Long = 1) {
        call.value = Call(id, peer, outgoing = true, stage = stage, muted = false, speaker = true)
    }

    override suspend fun call(peer: PeerId): Boolean {
        if (around.value.reach(peer) != CallReach.Ready) return false
        asked += "call"
        set(peer, CallStage.Calling, id = (call.value?.id ?: 0) + 1)
        return true
    }

    override fun accept() {
        asked += "accept"
    }

    override fun hangUp() {
        asked += "hang up"
        call.value = call.value?.copy(stage = CallStage.Over(CallOutcome.Ended, seconds = 0))
    }

    override fun mute(on: Boolean) {
        call.value = call.value?.copy(muted = on)
    }

    override fun speaker(on: Boolean) {
        call.value = call.value?.copy(speaker = on)
    }

    override fun goOn() {
        asked += "go on"
    }

    override fun dismiss(id: Long) {
        if (call.value?.id == id) call.value = null
    }

    companion object {
        val SAM = PeerId(0x1111111111111111L)
        val ANNA = PeerId(0x2222222222222222L)
    }
}
