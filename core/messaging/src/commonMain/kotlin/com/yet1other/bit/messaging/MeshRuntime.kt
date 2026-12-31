package com.yet1other.bit.messaging

import com.yet1other.bit.messaging.model.RuntimeMode
import kotlinx.coroutines.flow.StateFlow

/**
 * Starts and stops the whole stack (architecture §2.5). The calls run one after the other in the order they were made,
 * from any thread, so the last call wins: a [start] during a [stop] runs after it, a [stop] ends a start in progress.
 */
interface MeshRuntime {
    val mode: StateFlow<RuntimeMode>

    /**
     * Opens the vault, then builds and starts the stack. Without an identity (onboarding not done) it stops in
     * [RuntimeMode.NoIdentity], and with keys the phone still refuses in [RuntimeMode.Locked]; from both it may be
     * started again later. Idempotent while running. After a [stop] it builds a new stack: every session needs a new
     * handshake, the Outbox goes on where it was and a file goes on from its next part. Does nothing in
     * [RuntimeMode.Failed]: [stop] first.
     */
    fun start()

    /**
     * Ends scanning, advertising, every link and every session; [mode] is then [RuntimeMode.Stopped], from any mode.
     * Messages stay in the Outbox, and no text says Sending any more. Safe to repeat. The stop goes on when the caller
     * is cancelled.
     *
     * A link this phone made (as the central) gets up to 2 s to send what is queued and to say goodbye. A link the
     * other phone made ends at once: what is queued on it is not sent, and the neighbor is not told. Either way an
     * unsent text goes out after the next [start].
     *
     * Returns when every link is hung up, after 2.3 s at most plus what the database needs. The radio does not confirm
     * the end of the scan and of the GATT server, which may come a little later. So never take the return for a silent
     * radio: the wipe cuts the radio itself, first.
     */
    suspend fun stop()
}
