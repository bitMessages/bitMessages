package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Gets the sound of [talk] from a neighbor: the one that first told us of the talk, then the others that did, then all
 * the rest. When nothing comes it asks the next one too, and the one that answers first stays. [onSilent]: nothing came
 * from anybody for [CallLimits.LOST_MS]. Runs on the router's serial coroutine context.
 */
internal class SoundSource(
    val talk: KnownTalk,
    private val links: LinkManager,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val isIgnored: (PeerId) -> Boolean,
    private val onSilent: () -> Unit,
) {
    private val asked = LinkedHashMap<LinkId, PeerId>()

    /** Did not answer, since the last sound. */
    private val tried = HashSet<PeerId>()
    private var heardMs = clock.nowMs()
    private var nextAskMs = heardMs
    private var job: Job? = null

    fun start() {
        job = scope.launch {
            while (clock.nowMs() - heardMs < CallLimits.LOST_MS) {
                if (clock.nowMs() >= nextAskMs) askNext()
                else delay(minOf(nextAskMs, heardMs + CallLimits.LOST_MS) - clock.nowMs())
            }
            job = null
            onSilent()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        asked.keys.forEach { links.sendSpeechWant(it, talk.id, on = false) }
        asked.clear()
    }

    fun isAsked(link: LinkId): Boolean = link in asked

    /** A new piece came over [link]: no other neighbor has to send them. */
    fun onSound(link: LinkId) {
        heardMs = clock.nowMs()
        nextAskMs = heardMs + CallLimits.LIVE_ASK_NEXT_MS
        if (asked.size > 1) asked.keys.filter { it != link }.forEach(::drop)
        tried.clear()
    }

    /** Takes nothing more from [link]. */
    fun drop(link: LinkId) {
        if (asked.remove(link) != null) links.sendSpeechWant(link, talk.id, on = false)
    }

    fun onLinks(ready: Map<LinkId, LinkInfo>) {
        if (!asked.keys.retainAll(ready.keys) || asked.isNotEmpty() || job == null) return
        job?.cancel()
        nextAskMs = clock.nowMs()
        start()
    }

    private fun askNext() {
        val ready = links.links.value.values.associateBy { it.neighborHint }
        val waiting = talk.wants.mapNotNullTo(HashSet()) { links.links.value[it]?.neighborHint }
        val next =
            (talk.sources.keys + ready.keys).firstOrNull {
                it in ready && it !in tried && it !in waiting && it !in asked.values && !isIgnored(it)
            }
        if (next == null) {
            // Everybody was asked: from the first one again. It may have had no room, or not known of the talk.
            tried.clear()
            asked.clear()
        } else {
            tried += next
            val link = ready.getValue(next).id
            asked[link] = next
            links.sendSpeechWant(link, talk.id, on = true)
        }
        // The first sound comes from the speaker, over all the phones between.
        val hops = talk.sources[next] ?: (CallLimits.LIVE_HOPS - 1)
        nextAskMs = clock.nowMs() + CallLimits.LIVE_ASK_NEXT_MS * (hops.coerceIn(0, CallLimits.LIVE_HOPS - 1) + 1)
    }
}
