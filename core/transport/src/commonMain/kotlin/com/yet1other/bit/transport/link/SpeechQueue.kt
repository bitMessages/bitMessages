package com.yet1other.bit.transport.link

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.transport.SpeechSendResult
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The sound that waits on one link, at most [perTalk] packets of each talk. A new one drops the oldest of its talk.
 * [offer] comes from any thread, [next] from the writer of the link only.
 */
internal class SpeechQueue(private val perTalk: Int = CallLimits.SPEECH_QUEUE) {
    private class Waiting(val talk: Long, val frame: ByteArray)

    /** In a flow, because both sides change it at once. */
    private val waiting = MutableStateFlow<List<Waiting>>(emptyList())

    @Volatile private var lastOfferMs = NEVER

    val isEmpty: Boolean
        get() = waiting.value.isEmpty()

    fun offer(talk: Long, frame: ByteArray, now: Long): SpeechSendResult {
        lastOfferMs = now
        while (true) {
            val queued = waiting.value
            val oldest = if (queued.count { it.talk == talk } >= perTalk) queued.first { it.talk == talk } else null
            if (!waiting.compareAndSet(queued, queued.filter { it !== oldest } + Waiting(talk, frame))) continue
            return if (oldest == null) SpeechSendResult.Queued else SpeechSendResult.DroppedOldest
        }
    }

    fun next(): ByteArray? {
        while (true) {
            val queued = waiting.value
            val first = queued.firstOrNull() ?: return null
            if (waiting.compareAndSet(queued, queued.drop(1))) return first.frame
        }
    }

    /** Until when photos and files wait for the sound on this link; in the past when it carries none. */
    fun busyUntil(): Long = lastOfferMs + CallLimits.SPEECH_QUIET_MS

    private companion object {
        const val NEVER = Long.MIN_VALUE / 2
    }
}
