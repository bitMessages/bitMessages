package com.yet1other.bit.feature.tab.chats

import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Says whether the user listens to Live; the list does nothing with it. */
internal class TestLiveCalls : LiveCallRepository {
    override val call = MutableStateFlow<LiveCall?>(null)
    override val whoSpeaks = flowOf(null)
    override val loudness = flowOf(0f)
    override val isWarned = flowOf(false)

    override suspend fun setWarned() = error("not here")

    override fun open(): Boolean = error("not here")

    override fun leave() = error("not here")

    override fun talk() = error("not here")

    override fun stop() = error("not here")

    override fun mute(peer: PeerId, on: Boolean) = error("not here")

    override fun speaker(on: Boolean) = error("not here")

    override fun dismiss(id: Long) = error("not here")
}
