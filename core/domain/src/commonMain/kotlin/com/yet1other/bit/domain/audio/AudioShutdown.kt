package com.yet1other.bit.domain.audio

/**
 * The emergency wipe's stop for voice notes (ADR-052 amendment 1, rule 8): the note that plays and the one being
 * recorded end before any file is erased, so the sound and the microphone go off when the erase starts.
 *
 * After [shutDown] the graph's [AudioPlayer] and [AudioRecorder] start nothing again: a play or a start is refused.
 * A recording that was going ends at once and its part is dropped: [AudioRecorder.stop] answers false for it, and
 * [AudioRecorder.interruptions] tells the chat, so it is never sent. Its file stays in the drafts folder, which the
 * wipe deletes. Main thread. Safe to repeat. Throws when a part could not be stopped, after it tried every part.
 */
fun interface AudioShutdown {
    fun shutDown()
}
