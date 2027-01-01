package com.yet1other.bit.feature.call.question

/**
 * One sheet about a call. Who opens it keeps it in a slot of its own, and does what was answered. It asks the same for
 * as long as it is there.
 */
interface CallQuestionComponent {
    val question: CallQuestion

    fun onConfirmClicked()

    /** The other button: "Not now", "End the call". */
    fun onOtherClicked()

    /** The scrim, a swipe or back: what an answer that changes nothing does. */
    fun onDismissed()
}
