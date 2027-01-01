package com.yet1other.bit.feature.call.bar

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.call.OngoingCalls
import com.yet1other.bit.domain.call.group.GroupCallAround
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.FakeCallRepository
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import com.yet1other.bit.feature.call.FakeGroupCallRepository
import com.yet1other.bit.feature.call.FakeLiveCallRepository
import com.yet1other.bit.feature.call.FakePeers
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class CallBarComponentTest {

    private val dispatcher = StandardTestDispatcher()
    private val calls = FakeGroupCallRepository()
    private val live = FakeLiveCallRepository()
    private val lifecycle = LifecycleRegistry()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theBarShowsACallThatGoesOnWithoutThisPhone() =
        runTest(dispatcher) {
            val bar = bar(isLive = false)
            assertNull(bar.model.value.call)

            calls.around.value = mapOf(OTHER to CALL)
            runCurrent()
            assertNull(bar.model.value.call, "of another group")

            calls.around.value = mapOf(HIKE to CALL)
            runCurrent()
            val shown = assertIs<CallBarComponent.GroupCall>(bar.model.value.call)
            assertEquals(nameOf(ANNA), shown.host)
            assertEquals(listOf(nameOf(SAM)), shown.others)
            assertEquals(2, shown.count)
            assertEquals(0, shown.seconds)
            advanceTimeBy(2_001)
            assertEquals(shown.copy(seconds = 2), bar.model.value.call)

            calls.around.value = mapOf(HIKE to CALL.copy(isFull = true))
            runCurrent()
            assertEquals(shown.copy(seconds = 2, isFull = true), bar.model.value.call)

            calls.set(HIKE, ANNA, GroupCallStage.Talking(sinceMs = currentTime))
            runCurrent()
            assertNull(bar.model.value.call, "this phone is in it")

            lifecycle.destroy()
        }

    @Test
    fun theBarOfLiveNamesWhoSpeaks() =
        runTest(dispatcher) {
            val bar = bar(isLive = true)
            calls.around.value = mapOf(HIKE to CALL)
            runCurrent()
            assertNull(bar.model.value.call, "nobody speaks")

            live.whoSpeaks.value = ANNA
            runCurrent()
            assertEquals(CallBarComponent.LiveCall(nameOf(ANNA)), bar.model.value.call)

            live.set()
            runCurrent()
            assertNull(bar.model.value.call, "the user listens")

            live.leave()
            runCurrent()
            assertEquals(CallBarComponent.LiveCall(nameOf(ANNA)), bar.model.value.call)
            live.whoSpeaks.value = null
            runCurrent()
            assertNull(bar.model.value.call)

            lifecycle.destroy()
        }

    private fun TestScope.bar(isLive: Boolean): CallBarComponent {
        lifecycle.resume()
        return DefaultCallBarComponent(
                DefaultComponentContext(lifecycle),
                calls,
                live,
                OngoingCalls(FakeCallRepository(), calls, live),
                FakePeers,
                { currentTime },
                HIKE,
                flowOf(isLive),
            )
            .also { runCurrent() }
    }

    private fun nameOf(peer: PeerId): PeerName = FakePeers.of(peer).name

    private companion object {
        val HIKE = ChatId(5)
        val OTHER = ChatId(6)
        val CALL = GroupCallAround(ANNA, listOf(ANNA, SAM), startedMs = 0, isFull = false)
    }
}
