package com.yet1other.bit.feature.root.main

import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** The root only looks at [call], and takes away what is over. */
internal class FakeLiveCallRepository : LiveCallRepository {
    override val call = MutableStateFlow<LiveCall?>(null)
    override val whoSpeaks = flowOf(null)
    override val loudness = flowOf(0f)
    override val isWarned = flowOf(true)

    override suspend fun setWarned() = error("not here")

    override fun open(): Boolean = error("not here")

    override fun leave() = error("not here")

    override fun talk() = error("not here")

    override fun stop() = error("not here")

    override fun mute(peer: PeerId, on: Boolean) = error("not here")

    override fun speaker(on: Boolean) = error("not here")

    override fun dismiss(id: Long) {
        if (call.value?.id == id) call.value = null
    }
}
