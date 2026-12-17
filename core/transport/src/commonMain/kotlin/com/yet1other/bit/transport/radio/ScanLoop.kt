package com.yet1other.bit.transport.radio

import com.yet1other.bit.common.state.MonotonicClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The only place that starts and stops the platform scan, so both happen in the order they were asked for and
 * every start counts against one limit.
 *
 * Android silently ignores the 6th scan start of an app in 30 s: the scan then finds nothing. We start at most
 * [MAX_STARTS] times in any [WINDOW_MS]; a start over the limit waits, it is not lost. The newest request wins:
 * requests that come while a start waits add no second start, and [stop] cancels it.
 *
 * A running scan is refreshed every [refreshMs], because Android makes an unfiltered scan "opportunistic"
 * after 30 min: it then sees nothing unless another app scans (device run 2026-12-01: no reconnect for 400 s).
 * Null: no refresh. iOS has no such rule, and its refresh would stop the scan [SETTLE_MS] before it starts it again:
 * an app suspended in between has no scan and nothing that wakes it (ADR-041).
 *
 * [startEngine] and [stopEngine] must not throw.
 */
internal class ScanLoop(
    scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val startEngine: suspend () -> Unit,
    private val stopEngine: suspend () -> Unit,
    private val refreshMs: Long? = REFRESH_MS,
) {
    private data class Request(val scan: Boolean, val number: Int)

    private val requests = MutableStateFlow(Request(scan = false, number = 0))

    /** Times of the last [MAX_STARTS] starts. They outlive every [start] and [stop]. */
    private val starts = ArrayDeque<Long>()

    init {
        scope.launch { run() }
    }

    /** Always a fresh scan: after Bluetooth off and on the platform scan is gone (device run 2026-12-01). */
    fun start() = requests.update { Request(scan = true, it.number + 1) }

    fun stop() = requests.update { Request(scan = false, it.number + 1) }

    /** A fresh scan, only if one is wanted: after [stop], or before the first [start], it does nothing. */
    fun restart() = requests.update { if (it.scan) it.copy(number = it.number + 1) else it }

    private suspend fun run() {
        var request = requests.first { it.scan }
        while (true) {
            if (!request.scan) {
                stopEngine()
                request = newerThan(request)
                continue
            }
            // While a restart waits, the scan that runs now goes on.
            val newer = withTimeoutOrNull(startAllowedInMs()) { newerThan(request) }
            if (newer != null) {
                request = newer
                continue
            }
            // Android refuses to start a scan that still runs ("already started") and keeps the old one.
            stopEngine()
            startEngine()
            if (starts.size == MAX_STARTS) starts.removeFirst()
            starts.addLast(clock.nowMs())
            // Android registers a scan asynchronously; a stop before that does not reach it, and it runs on.
            delay(SETTLE_MS)
            request = if (refreshMs == null) {
                newerThan(request)
            } else {
                withTimeoutOrNull(refreshMs) { newerThan(request) } ?: request.also {
                    stopEngine()
                    delay(SETTLE_MS)
                }
            }
        }
    }

    private suspend fun newerThan(request: Request): Request = requests.first { it != request }

    private fun startAllowedInMs(): Long =
        if (starts.size < MAX_STARTS) 0 else (starts.first() + WINDOW_MS - clock.nowMs()).coerceAtLeast(0)

    companion object {
        const val MAX_STARTS = 4
        const val WINDOW_MS = 30_000L
        const val REFRESH_MS = 25 * 60_000L
        const val SETTLE_MS = 500L
    }
}
