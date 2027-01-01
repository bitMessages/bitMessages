package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** The wipe's stop for voice notes (ADR-052 amendment 1, rule 8). */
class AudioGateTest {

    private val player = FakePlayer()
    private val recorder = FakeRecorder()
    private val writes = DraftWrites()
    private val gate = AudioGate(player, recorder, writes)

    @Test
    fun untilTheStopEveryCallGoesThrough() {
        assertTrue(gate.player.play("a", 0))
        assertTrue(gate.recorder.start("b"))
        assertEquals(0.5f, gate.recorder.level())
        assertTrue(gate.recorder.stop())
        assertEquals(listOf("play a", "start b", "stop"), player.calls + recorder.calls)
    }

    @Test
    fun aNoteThatPlaysStopsAndNoNoteStartsAgain() {
        gate.player.play("a", 0)

        gate.shutDown()

        assertFalse(player.playing)
        assertFalse(gate.player.play("a", 0))
        assertEquals(listOf("play a", "stop"), player.calls)
    }

    @Test
    fun aRecordingEndsItsPartIsDroppedAndTheChatIsTold() =
        runTest(UnconfinedTestDispatcher()) {
            var told = false
            val listening = launch {
                gate.recorder.interruptions.first()
                told = true
            }
            gate.recorder.start("b")

            gate.shutDown()

            assertFalse(recorder.recording, "the microphone is off")
            assertTrue(told)
            assertFalse(gate.recorder.stop(), "the part is never kept, so never sent")
            assertFalse(gate.recorder.start("c"))
            assertEquals(0f, gate.recorder.level())
            assertEquals(listOf("start b", "stop"), recorder.calls)
            listening.cancel()
        }

    @Test
    fun aCallEndsWhatPlaysAndIsRecordedAndTheChatKeepsItsPart() =
        runTest(UnconfinedTestDispatcher()) {
            var told = false
            val listening = launch {
                gate.recorder.interruptions.first()
                told = true
            }
            gate.player.play("a", 0)
            gate.recorder.start("b")

            assertTrue(gate.giveWay())

            assertFalse(player.playing)
            assertFalse(recorder.recording)
            assertTrue(told)
            assertTrue(gate.recorder.stop(), "what was said before the call is a whole part")
            assertEquals(listOf("start b", "stop"), recorder.calls)
            listening.cancel()
        }

    @Test
    fun nothingStartsDuringACallAndEverythingAfterIt() {
        gate.giveWay()
        gate.giveWay()
        gate.takeBack()

        assertFalse(gate.player.play("a", 0))
        assertFalse(gate.recorder.start("b"))

        gate.takeBack()

        assertTrue(gate.player.play("a", 0))
        assertTrue(gate.recorder.start("b"))
    }

    @Test
    fun afterTheWipesStopNoCallTakesTheSound() {
        gate.shutDown()

        assertFalse(gate.giveWay())
    }

    @Test
    fun withNothingGoingTheRecorderIsLeftAlone() {
        gate.shutDown()
        gate.shutDown()

        assertEquals(listOf("stop"), player.calls)
        assertEquals(emptyList(), recorder.calls)
    }

    @Test
    fun aPlayerThatCannotStopStillLetsTheRecorderStopAndSaysSo() {
        player.failStop = true
        gate.recorder.start("b")

        assertFailsWith<IllegalStateException> { gate.shutDown() }

        assertFalse(recorder.recording)
        assertFalse(gate.player.play("a", 0))
        assertFalse(gate.recorder.start("c"))
        assertFalse(writes.write {}, "no file is written either")
    }

    @Test
    fun noFileIsWrittenAfterTheStop() {
        var files = 0
        assertTrue(writes.write { files++ })

        gate.shutDown()

        assertFalse(writes.write { files++ })
        assertEquals(1, files)
    }

    private class FakePlayer : AudioPlayer {
        val calls = mutableListOf<String>()
        var playing = false
        var failStop = false

        override fun play(path: String, fromMs: Long): Boolean {
            calls += "play $path"
            playing = true
            return true
        }

        override fun pause() {
            playing = false
        }

        override fun stop() {
            calls += "stop"
            if (failStop) throw IllegalStateException("player")
            playing = false
        }

        override fun isPlaying() = playing

        override fun positionMs() = 0L

        override fun durationMs(path: String): Long? = null
    }

    private class FakeRecorder : AudioRecorder {
        val calls = mutableListOf<String>()
        var recording = false

        override fun start(path: String): Boolean {
            calls += "start $path"
            recording = true
            return true
        }

        override fun level() = 0.5f

        override fun stop(): Boolean {
            calls += "stop"
            val kept = recording
            recording = false
            return kept
        }

        override val interruptions = MutableSharedFlow<Unit>()
    }
}
