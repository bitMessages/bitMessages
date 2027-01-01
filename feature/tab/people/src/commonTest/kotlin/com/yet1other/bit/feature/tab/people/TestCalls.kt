package com.yet1other.bit.feature.tab.people

import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow

/** Says who can be called; the calls themselves are none of the list's. */
internal class TestCalls : CallRepository {
    override val around = MutableStateFlow(CallsAround.Off)
    override val call = MutableStateFlow<Call?>(null)
    override val loudness = MutableStateFlow(0f)

    override suspend fun call(peer: PeerId): Boolean = error("not by the list")

    override fun accept() = Unit

    override fun hangUp() = Unit

    override fun mute(on: Boolean) = Unit

    override fun speaker(on: Boolean) = Unit

    override fun goOn() = Unit

    override fun dismiss(id: Long) = Unit
}
