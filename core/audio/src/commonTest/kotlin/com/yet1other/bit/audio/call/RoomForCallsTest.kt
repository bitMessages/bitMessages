package com.yet1other.bit.audio.call

import com.yet1other.bit.audio.AudioGate
import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RoomForCallsTest {
    private val gate = AudioGate(Notes, NoRecorder, DraftWrites())
    private val phone = Phone()

    private fun TestScope.calls() = RoomForCalls(phone, gate, UnconfinedTestDispatcher(testScheduler))

    @Test
    fun aNotePlaysAgainOnceTheLineIsClosedHoweverOften() = runTest {
        val calls = calls()
        val line = assertNotNull(calls.open(listen = false, speaker = true))
        assertFalse(gate.player.play("a", 0))

        line.close()
        line.close()

        assertEquals(1, phone.closed)
        assertTrue(gate.player.play("a", 0))
        assertNotNull(calls.open(listen = false, speaker = true))
        assertFalse(gate.player.play("a", 0), "the second close gave nothing back")
    }

    @Test
    fun aLineThatDoesNotOpenGivesTheRoomBack() = runTest {
        phone.opens = false

        assertNull(calls().open(listen = false, speaker = true))

        assertTrue(gate.player.play("a", 0))
    }

    @Test
    fun aCallThatEndsWhileItsLineOpensStillGetsItToClose() = runTest {
        phone.opensAfterMs = 100
        val calls = calls()
        val call = launch {
            val line = calls.open(listen = false, speaker = true)
            try {
                awaitCancellation()
            } finally {
                line?.close()
            }
        }
        delay(50)

        call.cancel()
        call.join()

        assertEquals(1, phone.closed)
        assertTrue(gate.player.play("a", 0))
    }

    private class Phone : CallAudio {
        var opens = true
        var opensAfterMs = 0L
        var closed = 0

        override val startsOnSpeaker = true

        override suspend fun supports(bitRate: Int) = true

        override fun encoder(bitRate: Int): FrameEncoder? = null

        override fun decoder(): FrameDecoder? = null

        override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? {
            delay(opensAfterMs)
            if (!opens) return null
            return object : CallLine {
                override val microphone: Flow<ShortArray> = emptyFlow()

                override fun play(frame: ShortArray) = Unit

                override fun setSpeaker(on: Boolean) = Unit

                override fun close() {
                    closed++
                }
            }
        }
    }

    private object Notes : AudioPlayer {
        override fun play(path: String, fromMs: Long) = true

        override fun pause() = Unit

        override fun stop() = Unit

        override fun isPlaying() = false

        override fun positionMs() = 0L

        override fun durationMs(path: String): Long? = null
    }

    private object NoRecorder : AudioRecorder {
        override val interruptions: Flow<Unit> = emptyFlow()

        override fun start(path: String) = true

        override fun level() = 0f

        override fun stop() = true
    }
}
