package com.yet1other.bit.data.call

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.messaging.GroupCalls
import com.yet1other.bit.messaging.call.model.GroupCallAround as AroundNow
import com.yet1other.bit.messaging.call.model.GroupCallNow
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Inject
internal class DefaultGroupCallRepository(private val calls: GroupCalls) : GroupCallRepository {

    override val call: Flow<GroupCall?> = calls.call.map { it?.toDomain() }

    override val speaking: Flow<Set<Int>> =
        calls.speaking.map { places ->
            (0 until Int.SIZE_BITS).filterTo(mutableSetOf()) { places ushr it and 1 == 1 }
        }

    override val around: Flow<Map<ChatId, GroupCallAround>> =
        calls.around.map { around ->
            around.entries.associate { (chat, call) -> ChatId(chat) to call.toDomain() }
        }

    override suspend fun start(chat: ChatId): Boolean = calls.start(chat.value)

    override suspend fun join(chat: ChatId): Boolean = calls.join(chat.value)

    override fun leave() = calls.leave()

    override fun mute(on: Boolean) = calls.mute(on)

    override fun speaker(on: Boolean) = calls.speaker(on)

    override fun goOn() = calls.goOn()

    override fun dismiss(id: Long) = calls.dismiss(id)

    private fun GroupCallNow.toDomain() =
        GroupCall(
            id,
            ChatId(chatId),
            host?.toDomain(),
            stage,
            people.mapValues { (_, peer) -> peer.toDomain() },
            muted,
            speaker,
        )

    private fun AroundNow.toDomain() =
        GroupCallAround(
            host.toDomain(),
            people.map { it.toDomain() },
            startedMs,
            isFull = people.size >= CallLimits.GROUP_PEOPLE,
        )
}
