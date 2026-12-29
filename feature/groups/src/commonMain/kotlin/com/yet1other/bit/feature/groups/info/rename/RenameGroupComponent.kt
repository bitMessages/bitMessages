package com.yet1other.bit.feature.groups.info.rename

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId

/** "Rename the group" (ADR-061): only its creator can. The page closes it on every [Output]. */
interface RenameGroupComponent {
    val model: Value<Model>

    /** What does not fit any more is not taken. */
    fun onNameChanged(text: String)

    fun onSaveClicked()

    fun onCancelClicked()

    /** [left]: characters that still fit, from 80 % of the limit on. [notSaved]: the phone could not store it, and it can be tapped again. */
    data class Model(val name: String, val left: Int?, val canSave: Boolean, val notSaved: Boolean = false)

    sealed interface Output {
        data object Closed : Output

        /** The group is not yours any more. */
        data object NotPossible : Output
    }

    fun interface Factory {
        /** [name]: the one it has now. */
        operator fun invoke(componentContext: ComponentContext, group: ChatId, name: String, onOutput: (Output) -> Unit): RenameGroupComponent
    }
}
