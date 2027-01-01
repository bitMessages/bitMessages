package com.yet1other.bit.feature.root.main

import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.chat.model.ChatId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** The root only looks at [call], and takes away what is over. */
internal class FakeGroupCallRepository : GroupCallRepository {
    override val call = MutableStateFlow<GroupCall?>(null)
    override val speaking = flowOf(emptySet<Int>())
    override val around = flowOf(emptyMap<ChatId, GroupCallAround>())

    override suspend fun start(chat: ChatId): Boolean = error("not here")

    override suspend fun join(chat: ChatId): Boolean = error("not here")

    override fun leave() = error("not here")

    override fun mute(on: Boolean) = error("not here")

    override fun speaker(on: Boolean) = error("not here")

    override fun goOn() = error("not here")

    override fun dismiss(id: Long) {
        if (call.value?.id == id) call.value = null
    }
}
