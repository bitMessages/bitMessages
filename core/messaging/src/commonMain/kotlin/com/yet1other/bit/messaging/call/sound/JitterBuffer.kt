package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.audio.SpeechFormat

/**
 * Packets come unevenly, the speaker plays evenly: this holds some sound back (ADR-047 §4). It begins with [startMs]
 * and grows by a packet each time it runs empty, up to [maxMs]. When it had sound to spare for [CALM_MS], it gives a
 * packet up, down to [minMs]. Counts in the frames it is asked for, so it needs no clock.
 */
internal class JitterBuffer(
    startMs: Int = CallLimits.JITTER_START_MS,
    private val minMs: Int = CallLimits.JITTER_MIN_MS,
    private val maxMs: Int = CallLimits.JITTER_MAX_MS,
) {
    sealed interface Taken {
        class Frame(val bytes: ByteArray) : Taken

        /** A packet was lost: its place is filled, and the sound goes on after it. */
        data object Lost : Taken

        /** Nothing to play yet. */
        data object Empty : Taken
    }

    private val packets = HashMap<Long, List<ByteArray>>()
    private var highest = -1L

    /** The packet that is played, and the frame in it. */
    private var packet = -1L
    private var frame = 0
    private var playing = false

    /** Sound held back, in ms. */
    var targetMs: Int = startMs
        private set

    /** The least that was left when a packet began, since [calmMs] began. */
    private var spareMs = Int.MAX_VALUE
    private var calmMs = 0

    private val storedMs: Int
        get() = if (packet < 0) 0 else ((highest - packet + 1).toInt() * PACKET_MS - frame * FRAME_MS).coerceAtLeast(0)

    /** False: its time is over, or it is here already. */
    fun put(number: Long, frames: List<ByteArray>): Boolean {
        // Until the sound begins, one that came out of order can still be the first.
        val notBegun = !playing && frame == 0 && highest - number < maxMs / PACKET_MS
        if (packet < 0 || (notBegun && number < packet)) packet = number
        if (number < packet || number in packets) return false
        packets[number] = frames
        if (number > highest) highest = number
        // After a gap in the air everything comes at once: what is too old to play goes.
        if (storedMs > maxMs + PACKET_MS) skipTo(highest - targetMs / PACKET_MS + 1)
        return true
    }

    /** The next 20 ms. */
    fun next(): Taken {
        if (!playing) {
            if (storedMs < targetMs) return Taken.Empty
            playing = true
        }
        if (frame == 0) {
            if (packet > highest) return runEmpty()
            breathe()
        }
        val frames = packets[packet]
        val taken = frames?.getOrNull(frame)?.let(Taken::Frame) ?: Taken.Lost
        if (++frame == CallLimits.FRAMES_PER_PACKET) skipTo(packet + 1)
        return taken
    }

    private fun runEmpty(): Taken {
        playing = false
        targetMs = (targetMs + PACKET_MS).coerceAtMost(maxMs)
        calm()
        return Taken.Empty
    }

    /** At the start of a packet: gives one up when there was always more than enough. */
    private fun breathe() {
        spareMs = minOf(spareMs, storedMs - PACKET_MS)
        calmMs += PACKET_MS
        if (calmMs < CALM_MS) return
        if (spareMs >= PACKET_MS && targetMs > minMs) {
            targetMs = (targetMs - PACKET_MS).coerceAtLeast(minMs)
            skipTo(packet + 1)
        }
        calm()
    }

    private fun calm() {
        spareMs = Int.MAX_VALUE
        calmMs = 0
    }

    private fun skipTo(number: Long) {
        packet = number
        frame = 0
        packets.keys.retainAll { it >= number }
    }

    companion object {
        const val CALM_MS = 10_000
        private const val FRAME_MS = SpeechFormat.FRAME_MS
        private const val PACKET_MS = CallLimits.PACKET_MS
    }
}
