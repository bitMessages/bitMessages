package com.yet1other.bit.data.call

import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId as DomainPeerId
import com.yet1other.bit.messaging.GroupCalls
import com.yet1other.bit.messaging.call.model.GroupCallAround as AroundNow
import com.yet1other.bit.messaging.call.model.GroupCallNow
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class DefaultGroupCallRepositoryTest {
    private val anna = PeerId(0x0101010101010101)
    private val engine = FakeGroupCalls()
    private val repository = DefaultGroupCallRepository(engine)

    @Test
    fun aCallIsTheEnginesWithTheIdsOfTheApp() = runTest {
        assertTrue(repository.join(ChatId(5)))

        assertEquals(
            GroupCall(
                id = 7,
                ChatId(5),
                host = DomainPeerId(0x0101010101010101),
                GroupCallStage.Joining,
                people = mapOf(0 to DomainPeerId(0x0101010101010101)),
                muted = false,
                speaker = true,
            ),
            repository.call.first(),
        )
    }

    @Test
    fun eachBitIsAPlace() = runTest {
        engine.speaking.value = 0b100101
        assertEquals(setOf(0, 2, 5), repository.speaking.first())
    }

    @Test
    fun theCallsAroundAreByTheirChats() = runTest {
        engine.around.value = mapOf(5L to AroundNow(callId = 7, anna, listOf(anna), startedMs = 40))
        val host = DomainPeerId(0x0101010101010101)
        assertEquals(
            mapOf(ChatId(5) to GroupCallAround(host, listOf(host), startedMs = 40, isFull = false)),
            repository.around.first(),
        )

        engine.around.value = mapOf(5L to AroundNow(callId = 7, anna, List(6) { anna }, startedMs = 40))
        assertTrue(repository.around.first().getValue(ChatId(5)).isFull)
    }

    private inner class FakeGroupCalls : GroupCalls {
        override val call = MutableStateFlow<GroupCallNow?>(null)
        override val speaking = MutableStateFlow(0)
        override val around = MutableStateFlow<Map<Long, AroundNow>>(emptyMap())

        override suspend fun start(chatId: Long): Boolean = error("not here")

        override suspend fun join(chatId: Long): Boolean {
            call.value =
                GroupCallNow(7, chatId, anna, GroupCallStage.Joining, mapOf(0 to anna), muted = false, speaker = true)
            return true
        }

        override fun leave() = Unit

        override fun mute(on: Boolean) = Unit

        override fun speaker(on: Boolean) = Unit

        override fun goOn() = Unit

        override fun dismiss(id: Long) = Unit
    }
}
