package com.yet1other.bit.data.call

import com.yet1other.bit.data.live.FakeSettingDao
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.peer.model.PeerId as DomainPeerId
import com.yet1other.bit.messaging.LiveCalls
import com.yet1other.bit.messaging.call.model.LiveCallNow
import com.yet1other.bit.messaging.call.model.LiveCallNow.Voice
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class DefaultLiveCallRepositoryTest {
    private val anna = PeerId(0x0101010101010101)
    private val sam = PeerId(0x0202020202020202)
    private val engine = FakeLiveCalls()
    private val settings = FakeSettingDao()
    private val repository = DefaultLiveCallRepository(engine, settings)

    private fun now(voice: Voice) =
        LiveCallNow(7, sinceMs = 40, voice, listOf(sam), setOf(anna), speaker = true, LiveCallEnd.MeshOff)

    private suspend fun voice(voice: Voice): LiveCallVoice? {
        engine.call.value = now(voice)
        return repository.call.first()?.voice
    }

    @Test
    fun aCallIsTheEnginesWithTheIdsOfTheApp() = runTest {
        engine.call.value = now(Voice.Theirs(anna, LiveCallSound.Weak, wasFirst = true))

        val annaHere = DomainPeerId(0x0101010101010101)
        assertEquals(
            LiveCall(
                id = 7,
                sinceMs = 40,
                LiveCallVoice.Theirs(annaHere, LiveCallSound.Weak, wasFirst = true),
                spokeBefore = listOf(DomainPeerId(0x0202020202020202)),
                muted = setOf(annaHere),
                speaker = true,
                LiveCallEnd.MeshOff,
            ),
            repository.call.first(),
        )
    }

    @Test
    fun everyTurnHasItsOwnVoice() = runTest {
        assertEquals(LiveCallVoice.Nobody(5, noMicrophone = true), voice(Voice.Nobody(5, noMicrophone = true)))
        assertEquals(LiveCallVoice.Starting, voice(Voice.Starting))
        assertEquals(LiveCallVoice.Mine(untilMs = 90), voice(Voice.Mine(untilMs = 90)))
    }

    @Test
    fun theWarningIsReadOnce() = runTest {
        assertFalse(repository.isWarned.first())
        repository.setWarned()
        assertTrue(DefaultLiveCallRepository(engine, settings).isWarned.first(), "also after the next start")
    }

    private class FakeLiveCalls : LiveCalls {
        override val call = MutableStateFlow<LiveCallNow?>(null)
        override val whoSpeaks = MutableStateFlow<PeerId?>(null)
        override val loudness = MutableStateFlow(0f)

        override fun open(): Boolean = error("not here")

        override fun leave() = Unit

        override fun talk() = Unit

        override fun stop() = Unit

        override fun mute(peer: PeerId, on: Boolean) = Unit

        override fun speaker(on: Boolean) = Unit

        override fun dismiss(id: Long) = Unit
    }
}
