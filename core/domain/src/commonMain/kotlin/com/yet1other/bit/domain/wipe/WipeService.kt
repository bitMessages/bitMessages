package com.yet1other.bit.domain.wipe

import kotlinx.coroutines.flow.StateFlow

/**
 * Emergency wipe (M9, C11; architecture §2.7, §3.7, §6.6) as its two ways in see it: the 3 s hold of the wipe screen
 * and the 5 s countdown of the title of Chats (ADR-039, amendment of 2026-12-22). Both are timed here, not in the UI,
 * so a screen that is recreated or closed can never start a wipe by itself. They exclude each other: while one runs, a
 * start of the other is ignored.
 *
 * Implemented in `:core:wipe`; resuming an unfinished wipe at launch is the app's start-up path, not the screen's.
 */
interface WipeService {
    val state: StateFlow<WipeState>

    /** "Hold to erase" is pressed: [WipeState.Holding] runs for [HOLD_MILLIS], then the wipe starts. */
    fun holdStarted()

    /** Released before the hold completed: nothing is erased. Ignored once the wipe has started. */
    fun holdReleased()

    /**
     * The long press on the title: [WipeState.CountingDown] runs for [COUNTDOWN_SECONDS] with no finger on the screen,
     * then the wipe starts. Only from [WipeState.Idle]; a second long press does not start it over.
     */
    fun countdownStarted()

    /** Stops the countdown at once: nothing is erased. Ignored when none runs and once the wipe has started. */
    fun countdownCancelled()

    companion object {
        /** The hold time the design approved (C11). */
        const val HOLD_MILLIS: Long = 3_000L

        /** The countdown after the long press on the title of Chats. */
        const val COUNTDOWN_SECONDS: Int = 5
    }
}
