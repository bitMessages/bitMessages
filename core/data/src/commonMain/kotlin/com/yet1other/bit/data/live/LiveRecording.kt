package com.yet1other.bit.data.live

/**
 * Starts recording the Live area: what the [LiveSource] receives, the left-the-area lines and the retention sweep.
 * Started with the mesh runtime (`DefaultIdentityRepository`), so packets that arrive before any screen asks for the
 * Live area are kept. Subscribed to [LiveSource.events] when it returns. Idempotent.
 */
interface LiveRecording {
    fun start()
}
