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

sealed interface WipeState {
    /** Nothing to do, or nothing done: "Erase everything?". */
    data object Idle : WipeState

    /** The hold runs; [progress] is 0..1 of [WipeService.HOLD_MILLIS]. */
    data class Holding(val progress: Float) : WipeState

    /** The countdown runs; [secondsLeft] goes from [WipeService.COUNTDOWN_SECONDS] to 1. */
    data class CountingDown(val secondsLeft: Int) : WipeState

    /** The hold or the countdown completed and the erase steps run (under 3 s). No way back from here. */
    data class Erasing(val step: WipeStep) : WipeState

    /**
     * [step] was the first to fail: "Wipe did not finish". The later ones ran all the same, so only what refused is
     * left. The marker stays, so the next try or launch runs the wipe again before anything else (§6.6).
     */
    data class Failed(val step: WipeStep) : WipeState

    /** Every step finished: the app ends its process and the next launch shows C1 with no sign of a wipe. */
    data object Done : WipeState
}

/** The steps of architecture §6.6 after the marker, in their order. */
enum class WipeStep {
    /** Writing the marker (step 0). */
    Marker,

    /** Advertising, scanning, links and the Android foreground service (step 1). */
    StopRuntime,

    /** The identity keys and every other secret (step 2): first, so nothing can be signed or read after it. */
    Keys,

    /** `app.db` with `-wal`, `-shm` and `-journal` (step 3). */
    Database,

    /** Media, partial transfers, avatars and caches (step 4). */
    Files,

    /** Notifications and Android dynamic shortcuts (step 5). */
    SystemTraces,

    /** Removing the marker (step 6). */
    Finish,
}
