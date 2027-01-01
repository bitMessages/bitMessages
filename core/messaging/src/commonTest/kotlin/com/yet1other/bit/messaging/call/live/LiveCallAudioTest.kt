package com.yet1other.bit.messaging.call.live

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.messaging.call.sound.FakeCallAudio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LiveCallAudioTest {
    private class Phone(val test: TestScope) {
        val audio = FakeCallAudio(voice = 1_000)
        val reports = mutableListOf<LiveSoundReport>()
        val sent = mutableListOf<ByteArray>()
        val sound =
            LiveCallAudio(
                test.backgroundScope,
                audio,
                MonotonicClock { test.testScheduler.currentTime },
                sent::add,
                reports::add,
            )

        fun change(line: LiveLine, forMs: Long) {
            sound.change(line)
            test.advanceTimeBy(forMs)
        }
    }

    private fun test(body: suspend Phone.() -> Unit) = runTest { Phone(this).body() }

    @Test
    fun theMicrophoneIsOffAsSoonAsTheTurnIsOver() = test {
        change(LiveLine.Speak, forMs = 1_000)
        assertEquals(listOf<LiveSoundReport>(LiveSoundReport.Microphone), reports)
        sound.change(LiveLine.Pause)
        test.runCurrent()
        assertEquals(0, audio.open)
        val said = sent.size
        test.advanceTimeBy(1_000)
        assertEquals(said, sent.size)
    }

    @Test
    fun aTurnThatIsOverBeforeTheMicrophoneIsThereGivesItBack() = test {
        audio.opensOn = StandardTestDispatcher(test.testScheduler)
        audio.opensIn = 300
        change(LiveLine.Speak, forMs = 100)
        change(LiveLine.Pause, forMs = 1_000)
        assertEquals(1, audio.lines)
        assertEquals(0, audio.open)
        assertEquals(emptyList(), reports)
    }

    @Test
    fun theLastWordsAreHeardAndThenTheSpeakerIsFree() = test {
        change(LiveLine.Hear(1), forMs = 1_000)
        change(LiveLine.Pause, forMs = 100)
        assertEquals(2, audio.open, "the line and the decoder")
        test.advanceTimeBy(1_000)
        assertEquals(0, audio.open)
    }

    @Test
    fun whoSpeaksRightAfterAnotherGetsTheSpeakerAlone() = test {
        change(LiveLine.Hear(1), forMs = 1_000)
        change(LiveLine.Pause, forMs = 100)
        change(LiveLine.Hear(2), forMs = 100)
        assertEquals(2, audio.lines)
        assertEquals(2, audio.open, "the line and the decoder")
        change(LiveLine.Pause, forMs = 100)
        change(LiveLine.Silence, forMs = 100)
        assertEquals(0, audio.open)
    }
}
