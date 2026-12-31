package com.yet1other.bit.debugtools

import com.yet1other.bit.common.Log
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.SendTextResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Debug deep links for the device tests (debug builds only):
 * - `bitmessage://debug/burst?count=100&intervalMs=0&tag=A` sends `count` numbered texts to the nearby peer, "<tag>
 *   <i>/<count>", each committed like a typed one.
 * - `bitmessage://debug/mark` marks the start of a disruption in the recovery timeline (in the stats).
 * - `bitmessage://debug/drop` hangs up every link at the radio: a lost connection for the other phone.
 * - `bitmessage://debug/stuck?on=1` (`on=0`) turns the forced D6 case on (off) through [forceStuckReopen]: our link
 *   ignores the neighbor's reopening LINK_HELLO (ADR-031 decision item 1). Anything but `on=1` turns it off.
 * - `bitmessage://debug/stats?id=<id>` logs the counters (no identifiers) and hands them to [report] (iOS writes them
 *   to a file in the app container, where `devicectl` can copy it). The log carries them in chunks,
 *   `stats[<id>:<k>/<n>] <part>` (see [statsLogLines]): Android cuts one log line at about 4 KB and the Timeline alone
 *   can be 10 KB. `scripts/device-test/dt.sh stats a` joins the chunks of its own id again.
 */
class DebugTools(
    private val messaging: Messaging,
    private val diagnostics: () -> String,
    private val report: (String) -> Unit = {},
    private val mark: () -> Unit = {},
    private val dropLinks: () -> Unit = {},
    private val forceStuckReopen: (Boolean) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val log: (String) -> Unit = { Log.i(TAG, it) },
) {
    fun handle(uri: String) {
        if (!uri.startsWith(PREFIX)) return
        val path = uri.removePrefix(PREFIX).substringBefore('?')
        val query =
            uri.substringAfter('?', "")
                .split('&')
                .filter { '=' in it }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
        when (path) {
            "burst" ->
                burst(
                    count = query["count"]?.toIntOrNull() ?: 100,
                    intervalMs = query["intervalMs"]?.toLongOrNull() ?: 0,
                    tag = query["tag"] ?: "burst",
                )
            "stats" -> {
                val text = diagnostics()
                statsLogLines(query["id"] ?: "-", text).forEach(log)
                report(text)
            }
            "mark" -> mark()
            "drop" -> dropLinks()
            "stuck" -> {
                val on = query["on"] == "1"
                forceStuckReopen(on)
                log("debug: stuck reopen ${if (on) "on" else "off"} (deep link)")
            }
            else -> Log.w(TAG, "unknown debug command")
        }
    }

    private fun burst(count: Int, intervalMs: Long, tag: String) {
        scope.launch {
            val peer = withTimeoutOrNull(60_000) { messaging.nearby.first { it.isNotEmpty() }.first() }
            if (peer == null) {
                Log.w(TAG, "burst: no peer nearby in 60 s")
                return@launch
            }
            val chat = messaging.chatWith(peer)
            Log.i(TAG, "burst start: $count")
            for (i in 1..count) {
                val result = messaging.sendText(chat, "$tag $i/$count")
                if (result !is SendTextResult.Committed) Log.w(TAG, "burst $i not committed")
                if (intervalMs > 0) delay(intervalMs)
            }
            Log.i(TAG, "burst committed: $count")
        }
    }

    private companion object {
        const val TAG = "DebugTools"
        const val PREFIX = "bitmessage://debug/"
    }
}

/** Characters per stats chunk: under Android's ~4 KB log entry even at 3 UTF-8 bytes per character. */
internal const val STATS_CHUNK_CHARS = 1000

/**
 * The stats [text] as log lines `stats[<id>:<k>/<n>] <part>`, k = 1..n, parts in order; joined they give [text] back.
 * [id] is the caller's (dt.sh sends one per request) so a reader never mixes two requests; it is cut to letters,
 * digits, `-` and `_`.
 */
internal fun statsLogLines(id: String, text: String, chunk: Int = STATS_CHUNK_CHARS): List<String> {
    val safeId = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(32).ifEmpty { "-" }
    val parts = if (text.isEmpty()) listOf("") else text.chunked(chunk)
    return parts.mapIndexed { i, part -> "stats[$safeId:${i + 1}/${parts.size}] $part" }
}
