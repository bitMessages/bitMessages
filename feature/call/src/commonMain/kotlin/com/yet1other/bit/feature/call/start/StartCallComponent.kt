package com.yet1other.bit.feature.call.start

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.call.question.CallQuestionComponent

/**
 * From a tap on a call button to the call: it starts at once when it can, and else [questionSlot] says what is in the
 * way, or what to know before. The screen with the button keeps it in a slot of its own and closes it on every
 * [Output]. The call itself shows over the whole app, from the root.
 */
interface StartCallComponent {
    val questionSlot: Value<ChildSlot<*, CallQuestionComponent>>

    sealed interface Output {
        /** It started, or the user left it. */
        data object Done : Output

        /** They cannot be called now: a voice message goes through the mesh. */
        data object RecordVoice : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            target: CallTarget,
            onOutput: (Output) -> Unit,
        ): StartCallComponent
    }
}
