package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.MutableStateFlow

/** One phone with Live: it does what it is told at once. */
internal class FakeLiveCallRepository : LiveCallRepository {
    override val call = MutableStateFlow<LiveCall?>(null)
    override val whoSpeaks = MutableStateFlow<PeerId?>(null)
    override val loudness = MutableStateFlow(0f)
    override val isWarned = MutableStateFlow(true)
    val asked = mutableListOf<String>()

    fun set(voice: LiveCallVoice = NOBODY, spokeBefore: List<PeerId> = emptyList()) {
        val now = call.value ?: LiveCall(id = 1, sinceMs = 0, voice, spokeBefore, emptySet(), speaker = true)
        call.value = now.copy(voice = voice, spokeBefore = spokeBefore)
    }

    fun speaks(peer: PeerId, sound: LiveCallSound = LiveCallSound.Good, wasFirst: Boolean = false) =
        set(LiveCallVoice.Theirs(peer, sound, wasFirst))

    fun over(end: LiveCallEnd) {
        call.value = call.value?.copy(voice = NOBODY, end = end)
    }

    override suspend fun setWarned() {
        isWarned.value = true
    }

    override fun open(): Boolean {
        asked += "open"
        set()
        return true
    }

    override fun leave() {
        asked += "leave"
        call.value = null
    }

    override fun talk() {
        asked += "talk"
    }

    override fun stop() {
        asked += "stop"
    }

    override fun mute(peer: PeerId, on: Boolean) {
        call.value = call.value?.let { it.copy(muted = if (on) it.muted + peer else it.muted - peer) }
    }

    override fun speaker(on: Boolean) {
        call.value = call.value?.copy(speaker = on)
    }

    override fun dismiss(id: Long) {
        if (call.value?.id == id) call.value = null
    }

    companion object {
        val NOBODY = LiveCallVoice.Nobody(pauseUntilMs = 0)
    }
}
