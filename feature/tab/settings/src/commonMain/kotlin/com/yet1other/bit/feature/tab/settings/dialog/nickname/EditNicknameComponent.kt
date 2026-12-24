package com.yet1other.bit.feature.tab.settings.dialog.nickname

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.identity.NicknameCheck

/**
 * C10 Edit nickname dialog: a text field with the counter, Save and Cancel. The field stops at 32 bytes (a paste is
 * cut at the last whole character). The status line under the nickname ("At camp B until Sunday", 60 bytes) is
 * beyond the code: the identity has no status yet.
 */
interface EditNicknameComponent {
    val model: Value<Model>

    fun onTextChanged(text: String)

    fun onSaveClicked()

    fun onCancelClicked()

    data class Model(
        val text: String,
        /** Why the text cannot be saved (shown after Save); null while there is nothing to say. */
        val error: NicknameCheck?,
        /** "Not saved" under the field: the phone could not store it. The text stays, and Save tries again. */
        val notSaved: Boolean,
        /** "2 left": characters that still fit; null below 80% of the limit (no counter). */
        val left: Int?,
    )

    fun interface Factory {
        /** [nickname]: the current nickname, the text the field starts with. [onFinished]: saved or cancelled. */
        operator fun invoke(
            componentContext: ComponentContext,
            nickname: String,
            onFinished: () -> Unit,
        ): EditNicknameComponent
    }
}
