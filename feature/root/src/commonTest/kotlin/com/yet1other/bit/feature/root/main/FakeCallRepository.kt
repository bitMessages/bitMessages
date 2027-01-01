package com.yet1other.bit.feature.root.main

import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** The root only looks at [call], and takes away what is over. */
internal class FakeCallRepository : CallRepository {
    override val around = flowOf(CallsAround.Off)
    override val call = MutableStateFlow<Call?>(null)
    override val loudness = MutableStateFlow(0f)

    override suspend fun call(peer: PeerId): Boolean = error("not here")

    override fun accept() = error("not here")

    override fun hangUp() = error("not here")

    override fun mute(on: Boolean) = error("not here")

    override fun speaker(on: Boolean) = error("not here")

    override fun goOn() = error("not here")

    override fun dismiss(id: Long) {
        if (call.value?.id == id) call.value = null
    }
}
