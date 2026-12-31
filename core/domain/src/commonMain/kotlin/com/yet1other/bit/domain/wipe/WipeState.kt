package com.yet1other.bit.domain.wipe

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
