package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/**
 * C11 emergency wipe confirmation (design: Wipe, Wipe-states, Wipe-entry, Flow-wipe). Entry: Settings > Emergency wipe,
 * the Android static app shortcut and the iOS Home Screen quick action ("Emergency wipe"), which open this screen
 * directly; there is no wipe without the hold. Close (top bar) and Cancel leave without erasing, except after a failed
 * step: the wipe marker is left then, so the screen stays until a new hold finishes the wipe.
 *
 * Four frames: ready ("Erase everything?", "This erases all chats and your identity. You cannot undo this."; with C10's
 * "Also erase Saved messages" off, [Model.keepsSaved], it says that Saved messages usually stay, ADR-052), holding (the
 * "Hold to erase" button fills over 3 s, progress bar; releasing early erases nothing), error ("Wipe did not finish",
 * "Some data is still on this phone. Hold the button again to retry. If it keeps failing, free up storage or delete the
 * app."), and after the wipe the C1 welcome with no sign of a wipe (the root shows onboarding once the identity is
 * gone). Icon delete_forever in every state; one strong haptic when the wipe starts; reduce motion drops the corner
 * morph, keeps the bar. Known limitation: holding is hard with tremor or Switch Access (the developer decides the
 * alternative).
 *
 * [DefaultWipeComponent] reports the hold to `WipeService` (`:core:wipe`), which times the 3 s and runs the erase
 * (architecture §2.7, §3.7). Entry points: Settings, the platform shortcut / quick action (§7.3, §7.4).
 */
interface WipeComponent {
    val model: Value<Model>

    /** "Hold to erase" pressed (pointer down, or a screen reader's double tap and hold). */
    fun onHoldStarted()

    /** Released before the wipe started: nothing is erased. */
    fun onHoldReleased()

    /**
     * Close (top bar), Cancel or back: leaves without erasing. Ignored while [State.Erasing] or not [Model.canLeave].
     */
    fun onCloseClicked()

    /**
     * Another window took the focus, as the notification shade does on Android without a pause: a [State.CountingDown]
     * that may be covered stops. The list that started it is not on the screen under this one and cannot see it.
     */
    fun onWindowFocusLost()

    data class Model(
        val state: State,
        /** The hold time (3 s, approved); the screen-reader progress says "Erasing in 2 seconds". */
        val holdMillis: Long,
        /**
         * False once a step has failed (also during a new hold from there): Close and Cancel are not shown and back is
         * ignored, because the next launch would finish the wipe with no hold over whatever was made after leaving.
         */
        val canLeave: Boolean = true,
        /**
         * C10 "Also erase Saved messages" is off: the wipe tries to keep them (ADR-052), so the ready frame says so and
         * does not ask "Erase everything?". False until the choice is read, when it cannot be read, and on a launch
         * with no app graph: erase is the default and the fallback. The wipe reads the choice again itself.
         */
        val keepsSaved: Boolean = false,
        /**
         * False while [State.Erasing] began with no hold on this screen: the countdown of the title of Chats ran out,
         * or a resume at launch runs. The screen then shows only that it erases, never the question and its hold
         * button.
         */
        val asks: Boolean = true,
    )

    sealed interface State {
        /** "Erase everything?". */
        data object Ready : State

        /** The hold runs: [progress] 0..1 of [Model.holdMillis]. */
        data class Holding(val progress: Float) : State

        /**
         * The countdown of the title of Chats runs and this screen was opened over it (a shortcut, ADR-039): the
         * countdown wins, so the button does nothing, and Close, Cancel and back stop it.
         */
        data class CountingDown(val secondsLeft: Int, val seconds: Int) : State

        /**
         * The hold or the countdown completed and the data is being erased (under 3 s; not drawn: full bar, button
         * disabled).
         */
        data object Erasing : State

        /** "Wipe did not finish": hold again to finish (the next launch also resumes from the marker). No way out. */
        data object Failed : State
    }

    sealed interface Output {
        data object Close : Output

        /**
         * Everything is erased. The screen stays at [State.Erasing]: nothing closes it, what comes next (C1 after a
         * restart or in a new root) takes its place.
         */
        data object Wiped : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): WipeComponent
    }
}
