package com.yet1other.bit.data.call

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.domain.peer.model.PeerId as DomainPeerId
import com.yet1other.bit.messaging.Calls
import com.yet1other.bit.messaging.call.model.CallNow
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class DefaultCallRepositoryTest {
    private val anna = PeerId(0x0101010101010101)
    private val engine = FakeCalls()
    private val settings = FakeSettingsRepository()
    private val repository = DefaultCallRepository(engine, settings, AppDispatchers())

    @Test
    fun theMeshSettingAndTheLinksSayWhoCanBeCalled() = runTest {
        val id = DomainPeerId(0x0101010101010101)
        assertEquals(CallReach.NotInRange, repository.around.first().reach(id))

        engine.near.value = mapOf(anna to true)
        assertEquals(CallReach.Ready, repository.around.first().reach(id))

        settings.setMeshOn(false)
        assertEquals(CallReach.MeshOff, repository.around.first().reach(id))
    }

    @Test
    fun aCallIsTheEnginesWithTheIdOfTheApp() = runTest {
        assertNull(repository.call.first())

        assertTrue(repository.call(DomainPeerId(0x0101010101010101)))

        assertEquals(
            Call(
                7,
                DomainPeerId(0x0101010101010101),
                outgoing = true,
                CallStage.Calling,
                muted = false,
                speaker = true,
            ),
            repository.call.first(),
        )
    }

    private class FakeCalls : Calls {
        override val support = MutableStateFlow(CallSupport.Yes)
        override val near = MutableStateFlow<Map<PeerId, Boolean>>(emptyMap())
        override val call = MutableStateFlow<CallNow?>(null)
        override val loudness = MutableStateFlow(0f)

        override suspend fun call(peer: PeerId): Boolean {
            call.value = CallNow(7, peer, outgoing = true, CallStage.Calling, muted = false, speaker = true)
            return true
        }

        override fun accept() = Unit

        override fun hangUp() = Unit

        override fun mute(on: Boolean) = Unit

        override fun speaker(on: Boolean) = Unit

        override fun goOn() = Unit

        override fun dismiss(id: Long) = Unit
    }
}
