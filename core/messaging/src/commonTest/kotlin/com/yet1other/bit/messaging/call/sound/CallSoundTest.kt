package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechSendResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CallSoundTest {
    /** Phones that hear each other without a link; [lost] loses everything. */
    private class Air(private val test: TestScope) {
        private val phones = HashMap<PeerId, Phone>()
        var lost = false
        var result = SpeechSendResult.Queued
        val sizes = mutableSetOf<Int>()

        inner class Phone(val self: PeerId, voice: Short) {
            val audio = FakeCallAudio(voice)
            val reports = mutableListOf<SoundReport>()
            val sent = mutableListOf<Long>()
            val sound =
                CallSound(
                    test.backgroundScope,
                    audio,
                    MonotonicClock { test.testScheduler.currentTime },
                    send = { to, frame -> carry(self, to, frame).also { sent += test.testScheduler.currentTime } },
                    report = reports::add,
                )

            fun hear(): Int {
                test.advanceTimeBy(2_000)
                return audio.played.last().toInt()
            }
        }

        fun phone(id: Long, voice: Short) = Phone(PeerId(id), voice).also { phones[it.self] = it }

        /** [place]: of [b], when [a] hosts a call of a group. */
        fun link(a: Phone, b: Phone, talkId: Long, place: Int? = null) {
            val key1 = ByteArray(32) { talkId.toByte() }
            val key2 = ByteArray(32) { (-talkId).toByte() }
            a.sound.add(
                TalkLeg(b.self, talkId),
                TalkCipher(talkId, a.self, b.self, key1.copyOf(), key2.copyOf()),
                place,
            )
            b.sound.add(TalkLeg(a.self, talkId), TalkCipher(talkId, b.self, a.self, key2.copyOf(), key1.copyOf()))
        }

        private fun carry(from: PeerId, to: PeerId, frame: TalkFrame): SpeechSendResult {
            sizes += frame.sealed.size
            if (!lost) phones.getValue(to).sound.received(from, frame)
            return result
        }
    }

    private fun sounds(body: suspend TestScope.(Air) -> Unit) = runTest { body(Air(this)) }

    private fun Air.two(): Pair<Air.Phone, Air.Phone> {
        val a = phone(1, voice = 1_000)
        val b = phone(2, voice = 2_000)
        link(a, b, talkId = 7)
        a.sound.open(speaker = true, muted = false)
        b.sound.open(speaker = false, muted = false)
        return a to b
    }

    @Test
    fun bothHearEachOther() = sounds { air ->
        val (a, b) = air.two()
        assertEquals(2_000, a.hear())
        assertEquals(1_000, b.hear())
        assertEquals(listOf<SoundReport>(SoundReport.Heard(TalkLeg(b.self, 7))), a.reports)
        assertEquals(setOf(CallLimits.PACKET_MS.toLong()), a.sent.zipWithNext { x, y -> y - x }.toSet())
        assertTrue(a.audio.onSpeaker && !b.audio.onSpeaker)
    }

    @Test
    fun aMutedMicrophoneSendsSilenceOfTheSameSize() = sounds { air ->
        val (a, b) = air.two()
        b.hear()
        a.sound.mute(true)
        assertEquals(0, b.hear())
        assertEquals(1, air.sizes.size, "nobody in the air can tell")
        a.sound.mute(false)
        assertEquals(1_000, b.hear())
    }

    @Test
    fun aHostGivesEachTheOthersWithoutThemselves() = sounds { air ->
        val host = air.phone(1, voice = 1_000)
        val b = air.phone(2, voice = 2_000)
        val c = air.phone(3, voice = 4_000)
        air.link(host, b, talkId = 7)
        air.link(host, c, talkId = 8)
        for (phone in listOf(host, b, c)) phone.sound.open(speaker = true, muted = false)
        assertEquals(6_000, host.hear())
        assertEquals(5_000, b.hear())
        assertEquals(3_000, c.hear())

        host.sound.remove(TalkLeg(c.self, 8))
        assertEquals(2_000, host.hear())
        assertEquals(1_000, b.hear())
        assertEquals(0, c.hear())
    }

    @Test
    fun aHostSaysWhoSpeaks() = sounds { air ->
        val host = air.phone(1, voice = 1_000)
        val b = air.phone(2, voice = 2_000)
        val c = air.phone(3, voice = 4_000)
        air.link(host, b, talkId = 7, place = 1)
        air.link(host, c, talkId = 8, place = 2)
        host.sound.open(speaker = true, muted = false, hosts = true)
        for (phone in listOf(b, c)) phone.sound.open(speaker = true, muted = false)
        b.hear()
        for (phone in listOf(host, b, c)) assertEquals(0b111, phone.sound.speaking.value)
        host.sound.mute(true)
        b.sound.mute(true)
        advanceTimeBy(CallLimits.SPEAKING_HOLD_MS / 2)
        assertEquals(0b111, c.sound.speaking.value, "a breath is no silence")
        b.hear()
        for (phone in listOf(host, b, c)) assertEquals(0b100, phone.sound.speaking.value)
        host.sound.remove(TalkLeg(c.self, 8))
        b.hear()
        assertEquals(0, host.sound.speaking.value)
    }

    @Test
    fun aHostSeesThatItsLinksAreFull() = sounds { air ->
        val (host, b) = air.phone(1, voice = 1_000) to air.phone(2, voice = 2_000)
        air.link(host, b, talkId = 7, place = 1)
        host.sound.open(speaker = true, muted = false, hosts = true)
        b.sound.open(speaker = true, muted = false)
        b.hear()
        assertTrue(SoundReport.Crowded(on = true) !in host.reports)
        air.result = SpeechSendResult.DroppedOldest
        b.hear()
        assertEquals(SoundReport.Crowded(on = true), host.reports.last())
        air.result = SpeechSendResult.Queued
        advanceTimeBy(CallLimits.HOST_LOSS_WINDOW_MS + 1_000)
        assertEquals(SoundReport.Crowded(on = false), host.reports.last())
    }

    @Test
    fun whoNeverSaysAnythingLeavesAHostInTheEnd() = sounds { air ->
        val (host, b) = air.phone(1, voice = 1_000) to air.phone(2, voice = 2_000)
        air.link(host, b, talkId = 7, place = 1)
        host.sound.open(speaker = true, muted = false, hosts = true)
        advanceTimeBy(CallLimits.LOST_MS + 500)
        assertTrue(SoundReport.Lost(TalkLeg(b.self, 7)) in host.reports)
    }

    @Test
    fun aGapIsWeakThenLostAndSoundMakesItGoodAgain() = sounds { air ->
        val (a, b) = air.two()
        val leg = TalkLeg(b.self, 7)
        a.hear()
        a.reports.clear()
        air.lost = true
        advanceTimeBy(CallLimits.WEAK_MS + 500)
        assertEquals(listOf<SoundReport>(SoundReport.Weak(leg, on = true)), a.reports)
        air.lost = false
        a.hear()
        assertEquals(SoundReport.Weak(leg, on = false), a.reports.last())
        air.lost = true
        advanceTimeBy(CallLimits.LOST_MS + 500)
        assertTrue(SoundReport.Lost(leg) in a.reports)
    }

    @Test
    fun theEndGivesEverythingBack() = sounds { air ->
        val (a, b) = air.two()
        a.hear()
        a.sound.close()
        b.sound.close()
        runCurrent()
        assertEquals(0, a.audio.open + b.audio.open)
        assertEquals(0f, a.sound.loudness.value)
        val sent = a.sent.size
        advanceTimeBy(1_000)
        assertEquals(sent, a.sent.size)
    }

    @Test
    fun aCallThatEndsWhileThePhoneGivesItsSoundGivesItBack() = sounds { air ->
        val a = air.phone(1, voice = 1)
        a.audio.opensOn = StandardTestDispatcher(testScheduler)
        a.audio.opensIn = 300
        a.sound.open(speaker = true, muted = false)
        advanceTimeBy(100)
        a.sound.close()
        // The next call waits for it.
        a.sound.open(speaker = true, muted = false)
        advanceTimeBy(1_000)
        assertEquals(2, a.audio.lines)
        assertEquals(1, a.audio.open)
        a.sound.speaker(false)
        runCurrent()
        assertTrue(!a.audio.onSpeaker, "the line of the next call is the one in use")
        a.sound.close()
        runCurrent()
        assertEquals(0, a.audio.open)
    }

    @Test
    fun aPhoneWithoutSoundSaysSo() = sounds { air ->
        val a = air.phone(1, voice = 1)
        a.audio.busy = true
        a.sound.open(speaker = true, muted = false)
        runCurrent()
        assertEquals(listOf<SoundReport>(SoundReport.None), a.reports)

        val b = air.phone(2, voice = 1)
        b.sound.open(speaker = true, muted = false)
        advanceTimeBy(100)
        b.audio.taken = true
        advanceTimeBy(100)
        assertEquals(listOf<SoundReport>(SoundReport.Taken), b.reports)
        assertEquals(0, b.audio.open)
    }
}
