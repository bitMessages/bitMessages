package com.yet1other.bit.messaging.call

import com.yet1other.bit.messaging.inner.CallPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.inner.KeyInPayload
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the calls say over the proven links, in the order it was decided: a link that is full is asked again. Used by
 * one coroutine at a time.
 */
internal class CallPost {
    private var last: Job? = null

    /** [payload] is encoded at once: its key may be zeroed before it is its turn. [run] null: the mesh is off. */
    fun send(run: CallRun?, to: PeerId, payload: CallPayload, failed: () -> Unit = {}) {
        if (run == null) return failed()
        val bytes = InnerPayload.encode(payload)
        val before = last
        last =
            run.scope.launch {
                before?.join()
                try {
                    var result = run.session.sendBound(to, bytes)
                    var tries = 1
                    while (result == SessionSendResult.Backpressure && tries++ < TRIES) {
                        delay(PAUSE_MS)
                        result = run.session.sendBound(to, bytes)
                    }
                    if (result !is SessionSendResult.Sent) failed()
                } finally {
                    KeyInPayload.forget(bytes)
                }
            }
    }

    private companion object {
        const val TRIES = 20
        const val PAUSE_MS = 100L
    }
}
