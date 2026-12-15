package com.yet1other.bit.domain.wipe

import kotlinx.coroutines.flow.StateFlow

/**
 * Emergency wipe (M9, C11; architecture §2.7, §3.7, §6.6) as the wipe screen sees it. The 3 s hold is timed here, not
 * in the UI, so a screen that is recreated or closed while holding can never start a wipe by itself.
 *
 * Implemented in `:core:wipe`; resuming an unfinished wipe at launch is the app's start-up path, not the screen's.
 */
interface WipeService {
    val state: StateFlow<WipeState>

    /** "Hold to erase" is pressed: [WipeState.Holding] runs for [HOLD_MILLIS], then the wipe starts. */
    fun holdStarted()

    /** Released before the hold completed: nothing is erased. Ignored once the wipe has started. */
    fun holdReleased()

    companion object {
        /** The hold time the design approved (C11). */
        const val HOLD_MILLIS: Long = 3_000L
    }
}

sealed interface WipeState {
    /** Nothing to do, or nothing done: "Erase everything?". */
    data object Idle : WipeState

    /** The hold runs; [progress] is 0..1 of [WipeService.HOLD_MILLIS]. */
    data class Holding(val progress: Float) : WipeState

    /** The hold completed and the erase steps run (under 3 s). No way back from here. */
    data class Erasing(val step: WipeStep) : WipeState

    /**
     * A step failed and the data that is left stays until the next try: "Wipe did not finish". The marker stays, so
     * the next launch resumes the wipe before anything else (§6.6).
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
