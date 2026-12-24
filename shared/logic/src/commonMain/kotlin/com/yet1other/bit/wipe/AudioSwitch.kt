package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.audio.AudioShutdown

/**
 * The current graph's voice-note player and recorder, as the emergency wipe reaches them from outside the graph
 * (ADR-052 amendment 1, rule 8). Each graph is [attach]ed when it is built; [stop] runs in the wipe's first step, so
 * the hold, the title countdown and every other way into the erase stop a note the same way. A resumed wipe at
 * launch has no graph, and nothing plays. Main thread.
 */
internal class AudioSwitch {
    private var current: AudioShutdown? = null

    fun attach(audio: AudioShutdown) {
        current = audio
    }

    /** A part that could not be stopped does not hold the wipe up: the erase goes on, and its files go with it. */
    fun stop() {
        val audio = current ?: return
        try {
            audio.shutDown()
        } catch (e: Exception) {
            Log.w(TAG, "voice not stopped before the wipe (${e::class.simpleName})")
        }
    }

    private companion object {
        const val TAG = "Wipe"
    }
}
