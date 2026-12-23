package com.yet1other.bit.audio

/**
 * A note player's hold on the phone's audio (the iOS audio session, Android's audio focus). It is taken on every play,
 * so one the system ended (a call) is taken again, but given back only when the note pauses, stops, plays to its end or
 * fails: a play that replaces the one before (a seek on the bar) keeps it, so music another app paused does not start
 * again for a moment in between.
 */
internal class AudioHold(private val onTake: () -> Boolean, private val onGiveBack: () -> Unit) {
    private var held = false

    /** True when the phone's audio is this player's; on a failure whatever was held is given back. */
    fun take(): Boolean {
        if (onTake()) {
            held = true
            return true
        }
        giveBack()
        return false
    }

    fun giveBack() {
        if (!held) return
        held = false
        onGiveBack()
    }
}
