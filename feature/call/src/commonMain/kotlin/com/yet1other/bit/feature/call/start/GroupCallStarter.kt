package com.yet1other.bit.feature.call.start

import com.yet1other.bit.domain.call.Battery
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.feature.call.question.CallQuestion
import kotlinx.coroutines.flow.first

/** Joins the call that goes on in [chat]; with none, this phone hosts one. */
internal class GroupCallStarter(
    private val calls: CallRepository,
    private val groupCalls: GroupCallRepository,
    private val groups: GroupRepository,
    private val battery: Battery,
    private val chat: ChatId,
) : CallStarter {
    override val with = OngoingCall.With.Group(chat)

    private suspend fun goingOn(): GroupCallAround? = groupCalls.around.first()[chat]

    override suspend fun reason(): CallQuestion? =
        when (calls.around.first().own) {
            CallReach.MeshOff -> CallQuestion.MeshOff
            CallReach.ThisPhoneCannot -> CallQuestion.PhoneCannot
            else -> CallQuestion.Full.takeIf { goingOn()?.isFull == true }
        }

    override suspend fun joins(): Boolean = goingOn() != null

    override suspend fun question(): CallQuestion? {
        if (joins()) return null
        val name = groups.group(chat).first()?.summary?.name ?: return null
        return CallQuestion.StartGroup(name, battery.isLow())
    }

    override suspend fun start(): Boolean = if (joins()) groupCalls.join(chat) else groupCalls.start(chat)
}
