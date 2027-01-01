package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.call.LossMeter
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.SpeechSendResult

/**
 * Hands sound to the neighbors that asked for it. One whose link drops too much of it gets no more for a while, and
 * asks another phone. Runs on the router's serial coroutine context.
 */
internal class SoundOut(private val links: LinkManager, private val clock: MonotonicClock) {
    private val losses = HashMap<LinkId, LossMeter>()
    private val refusedUntil = HashMap<LinkId, Long>()

    /** True when [link] gets the sound of [talk] from now on. */
    fun want(talk: KnownTalk, link: LinkId): Boolean {
        if (link in talk.wants) return true
        if (!talk.canGoOn || talk.isBeaten || talk.wants.size >= CallLimits.LIVE_LINKS) return false
        if (link !in links.links.value || clock.nowMs() < (refusedUntil[link] ?: 0)) return false
        losses.remove(link)
        return talk.wants.add(link)
    }

    /** How many links took [frame]. */
    fun send(talk: KnownTalk, frame: ByteArray): Int {
        val now = clock.nowMs()
        return talk.wants.toList().count { link ->
            val result = links.sendSpeech(link, talk.id, frame)
            val loss =
                losses.getOrPut(link) { LossMeter(CallLimits.LIVE_LOSS_WINDOW_MS, CallLimits.LIVE_MAX_LOSS_PERCENT) }
            loss.sent(dropped = result == SpeechSendResult.DroppedOldest, now)
            if (loss.isOver(now)) refusedUntil[link] = now + CallLimits.LIVE_LOSS_WINDOW_MS
            if (result == SpeechSendResult.LinkGone || loss.isOver(now)) talk.wants -= link
            result != SpeechSendResult.LinkGone
        }
    }

    fun onLinks(ready: Map<LinkId, LinkInfo>) {
        losses.keys.retainAll(ready.keys)
        refusedUntil.keys.retainAll(ready.keys)
    }
}
