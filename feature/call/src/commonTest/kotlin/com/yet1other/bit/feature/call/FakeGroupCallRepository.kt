package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeGroups.YOU
import kotlinx.coroutines.flow.MutableStateFlow

/** One phone with the calls of its groups: it does what it is told at once. */
internal class FakeGroupCallRepository : GroupCallRepository {
    override val call = MutableStateFlow<GroupCall?>(null)
    override val speaking = MutableStateFlow(emptySet<Int>())
    override val around = MutableStateFlow(emptyMap<ChatId, GroupCallAround>())
    val asked = mutableListOf<String>()

    fun set(chat: ChatId, host: PeerId?, stage: GroupCallStage, people: List<PeerId> = listOf(host ?: YOU, YOU)) {
        val places = people.distinct().withIndex().associate { (place, peer) -> place to peer }
        call.value = GroupCall(id = 1, chat, host, stage, places, muted = false, speaker = true)
    }

    override suspend fun start(chat: ChatId): Boolean {
        asked += "start"
        set(chat, host = null, GroupCallStage.Talking(sinceMs = 0))
        return true
    }

    override suspend fun join(chat: ChatId): Boolean {
        asked += "join"
        set(chat, host = ANNA, GroupCallStage.Joining)
        return true
    }

    override fun leave() {
        asked += "leave"
        call.value = null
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

    fun over(outcome: GroupCallOutcome) {
        call.value = call.value?.copy(stage = GroupCallStage.Over(outcome))
    }
}
