package com.yet1other.bit.feature.chat.voice

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.stop
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Output
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Phase
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Reason
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Every phase change on virtual time: the fakes stand for the platform recorder, player, joiner and folder. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRecorderComponentTest {

    private val scheduler = TestCoroutineScheduler()
    private val folder = FakeFolder()
    private val recorder = FakeRecorder(folder)
    private val player = FakePlayer { scheduler.currentTime }
    private val joiner = FakeJoiner(folder)
    private val microphone = FakeMicrophone()
    private val drafts = FakeDrafts(folder)
    private val outputs = mutableListOf<Output>()
    private val lifecycles = mutableListOf<LifecycleRegistry>()

    @BeforeTest fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun recorder(handsFree: Boolean = false): VoiceRecorderComponent {
        val lifecycle = LifecycleRegistry().also { it.resume() }
        lifecycles += lifecycle
        val component =
            DefaultVoiceRecorderComponent(
                DefaultComponentContext(lifecycle),
                recorder,
                player,
                joiner,
                microphone,
                drafts,
                handsFree,
                outputs::add,
            )
        scheduler.runCurrent()
        return component
    }

    /** Advances by [ms] of virtual time and runs what is due. */
    private fun pass(ms: Long) {
        scheduler.advanceTimeBy(ms)
        scheduler.runCurrent()
    }

    private val VoiceRecorderComponent.now
        get() = model.value

    @Test
    fun holding_turns_into_recording_after_200_ms() {
        val component = recorder()
        assertEquals(Phase.Holding, component.now.phase)
        assertTrue(recorder.running)
        pass(199)
        assertEquals(Phase.Holding, component.now.phase)
        pass(1)
        assertEquals(Phase.Recording, component.now.phase)
        assertEquals(2, component.now.levels.size)
    }

    @Test
    fun a_tap_is_no_recording_and_leaves_no_file() {
        val component = recorder()
        pass(150)
        component.onReleased()
        val second = recorder()
        pass(100)
        second.onReleased()
        assertEquals(listOf<Output>(Output.TooShort, Output.TooShort), outputs, "the parent says to hold")
        assertTrue(folder.files.isEmpty())
        assertFalse(recorder.running)
    }

    @Test
    fun a_quick_slide_to_cancel_is_no_tap() {
        val component = recorder()
        pass(100)
        component.onHoldCancelled()
        component.onReleased()
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun release_while_recording_sends_the_file() {
        val component = recorder()
        pass(3_000)
        component.onReleased()
        val sent = assertIs<Output.Sent>(outputs.single())
        assertEquals("0:03", sent.duration)
        assertEquals(30, sent.levels.size)
        assertEquals(setOf(sent.file), folder.files)
        assertFalse(recorder.running)
        // The parent owns it now: closing the recorder keeps it.
        lifecycles.last().destroy()
        assertEquals(setOf(sent.file), folder.files)
    }

    @Test
    fun one_level_per_100_ms_in_0_to_1() {
        recorder.nextLevels = ArrayDeque(listOf(-0.5f, 0.4f, 7f, Float.NaN))
        val component = recorder()
        pass(1_000)
        val levels = component.now.levels
        assertEquals(10, levels.size)
        assertEquals(listOf(0f, 0.4f, 1f, 0f), levels.take(4))
        assertTrue(levels.all { it in 0f..1f })
    }

    @Test
    fun warns_from_50_s_and_stops_into_review_at_60_s() {
        val component = recorder()
        component.onLocked()
        pass(49_900)
        assertFalse(component.now.nearLimit)
        pass(100)
        assertTrue(component.now.nearLimit)
        assertEquals("0:50", component.now.elapsed)
        pass(9_900)
        assertEquals(Phase.Locked, component.now.phase)
        pass(100)
        assertEquals(Phase.Review, component.now.phase)
        assertEquals("1:00", component.now.elapsed)
        assertEquals(600, component.now.levels.size)
        assertFalse(recorder.running)
        // Never sends by itself.
        pass(10_000)
        assertTrue(outputs.isEmpty())
    }

    @Test
    fun held_recording_stops_into_review_at_60_s_too() {
        val component = recorder()
        pass(60_000)
        assertEquals(Phase.Review, component.now.phase)
        component.onReleased()
        assertTrue(outputs.isEmpty())
    }

    @Test
    fun sliding_left_cancels_at_once_and_the_next_recording_works() {
        val component = recorder()
        pass(1_000)
        component.onHoldCancelled()
        assertEquals(listOf<Output>(Output.Cancelled), outputs, "before the finger is up")
        assertFalse(recorder.running)
        assertTrue(folder.files.isEmpty())
        component.onReleased()
        pass(1_000)
        assertEquals(1, outputs.size, "the lift sends nothing")

        val next = recorder()
        pass(1_000)
        next.onReleased()
        assertEquals(setOf(assertIs<Output.Sent>(outputs.last()).file), folder.files)
    }

    @Test
    fun locked_keeps_recording_after_release_and_stop_goes_to_review() {
        val component = recorder()
        pass(500)
        component.onLocked()
        component.onReleased()
        assertEquals(Phase.Locked, component.now.phase)
        pass(500)
        assertEquals(10, component.now.levels.size)
        component.onStopClicked()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals(1, folder.files.size)
        assertTrue(outputs.isEmpty())
    }

    @Test
    fun send_while_locked_sends_what_was_recorded() {
        val component = recorder()
        component.onLocked()
        pass(2_000)
        component.onSendClicked()
        val sent = assertIs<Output.Sent>(outputs.single())
        assertEquals("0:02", sent.duration)
        assertEquals(setOf(sent.file), folder.files)
    }

    @Test
    fun delete_in_locked_and_review_removes_the_file() {
        val locked = recorder()
        locked.onLocked()
        pass(1_000)
        locked.onDeleteClicked()
        val review = recorder()
        review.onLocked()
        pass(1_000)
        review.onStopClicked()
        review.onDeleteClicked()
        assertEquals(listOf<Output>(Output.Cancelled, Output.Cancelled), outputs)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun record_more_appends_and_keeps_one_level_per_100_ms() {
        val component = recorder()
        component.onLocked()
        pass(2_000)
        component.onStopClicked()
        component.onRecordMoreClicked()
        assertEquals(Phase.Locked, component.now.phase)
        assertEquals(2, folder.files.size)
        pass(1_500)
        component.onStopClicked()
        scheduler.runCurrent()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals("0:03", component.now.elapsed)
        assertEquals(35, component.now.levels.size)
        val joined = folder.files.single()
        assertEquals(2, joiner.joined.single().size)
        assertEquals(listOf(joined), listOf(joiner.lastTarget))
        component.onSendClicked()
        assertEquals(joined, assertIs<Output.Sent>(outputs.single()).file)
    }

    @Test
    fun record_more_stops_at_60_s_in_total() {
        val component = recorder()
        component.onLocked()
        pass(40_000)
        component.onStopClicked()
        component.onRecordMoreClicked()
        pass(20_000)
        scheduler.runCurrent()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals(600, component.now.levels.size)
        component.onRecordMoreClicked()
        assertEquals(Phase.Review, component.now.phase)
        assertFalse(recorder.running)
    }

    @Test
    fun a_failed_join_keeps_the_note_from_before_record_more() {
        joiner.succeeds = false
        val component = recorder()
        component.onLocked()
        pass(2_000)
        component.onStopClicked()
        val first = folder.files.single()
        component.onRecordMoreClicked()
        pass(1_000)
        component.onStopClicked()
        scheduler.runCurrent()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals(20, component.now.levels.size)
        assertEquals(setOf(first), folder.files)
    }

    @Test
    fun play_pause_seek_and_back_to_the_start_at_the_end() {
        val component = recorder()
        component.onLocked()
        pass(4_000)
        component.onStopClicked()
        player.duration = 4_000
        component.onPlayClicked()
        assertTrue(component.now.playing)
        assertEquals(0L, player.startedAt)
        pass(1_000)
        assertEquals(0.25f, component.now.position)
        component.onPlayClicked()
        assertFalse(component.now.playing)
        assertFalse(player.playing)
        assertEquals(0.25f, component.now.position)
        component.onSeek(0.5f)
        assertEquals(0.5f, component.now.position)
        assertFalse(player.playing)
        component.onPlayClicked()
        assertEquals(2_000L, player.startedAt)
        component.onSeek(0.75f)
        assertEquals(3_000L, player.startedAt)
        assertTrue(component.now.playing)
        pass(1_000)
        assertFalse(component.now.playing)
        assertEquals(0f, component.now.position)
    }

    @Test
    fun a_call_stops_recording_into_review_and_keeps_it() {
        val component = recorder()
        pass(3_000)
        recorder.interrupt()
        scheduler.runCurrent()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals("0:03", component.now.elapsed)
        assertEquals(1, folder.files.size)
        assertTrue(outputs.isEmpty())
    }

    @Test
    fun an_interrupted_part_the_platform_could_not_finish_says_so() {
        val component = recorder()
        component.onLocked()
        pass(1_000)
        recorder.stopSucceeds = false
        recorder.interrupt()
        scheduler.runCurrent()
        assertEquals(listOf<Output>(Output.Unavailable(Reason.RecordingFailed)), outputs)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun the_background_stops_recording_into_review() {
        val component = recorder()
        component.onLocked()
        pass(2_000)
        lifecycles.last().stop()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals(1, folder.files.size)
        assertFalse(recorder.running)
    }

    @Test
    fun closing_the_screen_deletes_the_note() {
        val component = recorder()
        component.onLocked()
        pass(2_000)
        component.onStopClicked()
        component.onRecordMoreClicked()
        pass(1_000)
        lifecycles.last().destroy()
        assertTrue(folder.files.isEmpty())
        assertFalse(recorder.running)
        assertTrue(outputs.isEmpty())
    }

    @Test
    fun a_touch_the_system_cancels_sends_nothing_and_leaves_no_file() {
        val component = recorder()
        pass(3_000)
        component.onHoldCancelled()
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertTrue(folder.files.isEmpty())
        assertFalse(recorder.running)
    }

    @Test
    fun a_cancelled_touch_leaves_a_locked_recording_going() {
        val component = recorder()
        pass(500)
        component.onLocked()
        component.onHoldCancelled()
        pass(500)
        assertTrue(outputs.isEmpty())
        assertEquals(Phase.Locked, component.now.phase)
        assertTrue(recorder.running)
    }

    @Test
    fun a_touch_cancelled_before_the_microphone_answers_records_nothing() {
        microphone.answersAfterMs = 300
        val component = recorder()
        component.onHoldCancelled()
        component.onReleased()
        pass(500)
        assertEquals(listOf<Output>(Output.Cancelled), outputs, "not a tap")
        assertEquals(0, recorder.starts)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun a_finger_up_before_the_microphone_answers_records_nothing() {
        microphone.answersAfterMs = 300
        val component = recorder()
        pass(100)
        component.onReleased()
        pass(500)
        assertEquals(listOf<Output>(Output.TooShort), outputs, "a tap")
        assertEquals(0, recorder.starts)
        assertFalse(recorder.running)
        assertTrue(folder.files.isEmpty())
    }

    /** A quick slide up before the microphone answers: the lock is kept and the recording starts locked. */
    @Test
    fun a_lock_before_the_microphone_answers_starts_the_recording_locked() {
        microphone.answersAfterMs = 300
        val component = recorder()
        pass(100)
        component.onLocked()
        assertEquals(Phase.Locked, component.now.phase, "the buttons show at once")
        pass(300)
        assertTrue(recorder.running)
        component.onReleased()
        pass(1_000)
        assertEquals(Phase.Locked, component.now.phase, "never recording without a finger or a button")
        assertTrue(outputs.isEmpty())
        component.onStopClicked()
        assertEquals(Phase.Review, component.now.phase)
        component.onSendClicked()
        assertIs<Output.Sent>(outputs.single())
    }

    @Test
    fun the_app_going_away_before_the_microphone_answers_records_nothing() {
        microphone.answersAfterMs = 300
        recorder()
        lifecycles.last().stop()
        pass(500)
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertEquals(0, recorder.starts)
        assertFalse(recorder.running)
    }

    @Test
    fun a_refused_microphone_records_nothing() {
        microphone.permission = MicrophonePermission.Denied
        recorder()
        assertEquals(listOf<Output>(Output.Unavailable(Reason.MicrophoneDenied)), outputs)
        assertEquals(0, recorder.starts)
    }

    @Test
    fun the_first_hold_only_asks() {
        microphone.permission = MicrophonePermission.NotAsked
        microphone.answer = MicrophonePermission.Granted
        recorder()
        assertEquals(1, microphone.asked)
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertEquals(0, recorder.starts)
        microphone.answer = MicrophonePermission.Denied
        microphone.permission = MicrophonePermission.NotAsked
        recorder()
        assertEquals(Output.Unavailable(Reason.MicrophoneDenied), outputs.last())
    }

    @Test
    fun hands_free_starts_locked_and_sends_only_on_send() {
        val component = recorder(handsFree = true)
        assertEquals(Phase.Locked, component.now.phase)
        assertTrue(recorder.running)
        pass(2_000)
        component.onReleased()
        component.onHoldCancelled()
        assertEquals(Phase.Locked, component.now.phase, "no finger to lift or lose")
        assertTrue(outputs.isEmpty())
        component.onSendClicked()
        assertEquals("0:02", assertIs<Output.Sent>(outputs.single()).duration)
    }

    @Test
    fun hands_free_shows_its_buttons_before_the_microphone_answers() {
        microphone.answersAfterMs = 300
        val component = recorder(handsFree = true)
        assertEquals(Phase.Locked, component.now.phase)
        component.onDeleteClicked()
        pass(500)
        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertEquals(0, recorder.starts)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun hands_free_records_once_the_microphone_is_allowed() {
        microphone.permission = MicrophonePermission.NotAsked
        microphone.answer = MicrophonePermission.Granted
        val component = recorder(handsFree = true)
        assertEquals(1, microphone.asked)
        assertEquals(Phase.Locked, component.now.phase)
        assertTrue(recorder.running, "nothing is held, so the answer starts the recording")
        assertTrue(outputs.isEmpty())
    }

    /** The system's question takes the touch away; whatever the finger did, the first hold records nothing. */
    @Test
    fun the_first_hold_records_nothing_however_it_ends() {
        microphone.permission = MicrophonePermission.NotAsked
        microphone.answer = MicrophonePermission.Granted
        microphone.answersAfterMs = 300
        recorder().onHoldCancelled()
        pass(500)
        microphone.permission = MicrophonePermission.NotAsked
        recorder().onLocked()
        pass(500)
        microphone.permission = MicrophonePermission.NotAsked
        recorder()
        pass(500)
        assertEquals(listOf<Output>(Output.Cancelled, Output.Cancelled, Output.Cancelled), outputs)
        assertEquals(0, recorder.starts)
        assertTrue(folder.files.isEmpty())
        recorder()
        pass(500)
        assertEquals(1, recorder.starts, "the next hold records")
    }

    @Test
    fun a_failed_start_says_so_and_leaves_no_file() {
        recorder.startSucceeds = false
        recorder()
        assertEquals(listOf<Output>(Output.Unavailable(Reason.RecordingFailed)), outputs)
        assertTrue(folder.files.isEmpty())
    }

    @Test
    fun record_more_that_fails_to_start_keeps_the_review() {
        val component = recorder()
        component.onLocked()
        pass(1_000)
        component.onStopClicked()
        recorder.startSucceeds = false
        component.onRecordMoreClicked()
        assertEquals(Phase.Review, component.now.phase)
        assertEquals(1, folder.files.size)
        assertTrue(outputs.isEmpty())
    }

    /** The draft files the fakes write: a path exists once it is in [files]. */
    private class FakeFolder {
        val files = mutableSetOf<String>()
    }

    private class FakeDrafts(private val folder: FakeFolder) : VoiceDrafts {
        private var next = 0

        override fun newPath(): String = "draft-${next++}.wav"

        override fun delete(path: String) {
            folder.files -= path
        }

        override fun clean() = folder.files.clear()
    }

    private class FakeRecorder(private val folder: FakeFolder) : AudioRecorder {
        var running = false
        var starts = 0
        var startSucceeds = true
        var stopSucceeds = true
        var nextLevels = ArrayDeque<Float>()
        private val flow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        override fun start(path: String): Boolean {
            if (!startSucceeds) return false
            starts++
            running = true
            folder.files += path
            return true
        }

        override fun level(): Float = nextLevels.removeFirstOrNull() ?: 0.5f

        override fun stop(): Boolean {
            running = false
            return stopSucceeds
        }

        override val interruptions = flow

        fun interrupt() {
            running = false
            flow.tryEmit(Unit)
        }
    }

    /** Plays in virtual time: the position moves with the test scheduler's clock. */
    private class FakePlayer(private val now: () -> Long) : AudioPlayer {
        var duration = 0L
        var playing = false
        var startedAt = -1L
        private var base = 0L
        private var since = 0L

        override fun play(path: String, fromMs: Long): Boolean {
            playing = true
            startedAt = fromMs
            base = fromMs
            since = now()
            return true
        }

        override fun pause() {
            base = positionMs()
            playing = false
        }

        override fun stop() {
            playing = false
            base = 0
        }

        override fun isPlaying(): Boolean {
            if (playing && positionMs() >= duration) pause()
            return playing
        }

        override fun positionMs(): Long = if (playing) (base + now() - since).coerceAtMost(duration) else base

        override fun durationMs(path: String): Long = duration
    }

    private class FakeJoiner(private val folder: FakeFolder) : AudioJoiner {
        var succeeds = true
        val joined = mutableListOf<List<String>>()
        var lastTarget: String? = null

        override suspend fun join(parts: List<String>, target: String): Boolean {
            joined += parts
            lastTarget = target
            if (succeeds) folder.files += target
            return succeeds
        }
    }

    private class FakeMicrophone : MicrophoneAccess {
        var permission = MicrophonePermission.Granted
        var answer = MicrophonePermission.Granted
        var asked = 0

        /** How long the platform takes to say whether the microphone may be used. */
        var answersAfterMs = 0L

        override suspend fun current(): MicrophonePermission {
            delay(answersAfterMs)
            return permission
        }

        override suspend fun request(): MicrophonePermission {
            asked++
            permission = answer
            return answer
        }

        override fun openSettings() = Unit
    }
}
