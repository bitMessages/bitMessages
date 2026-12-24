package com.yet1other.bit.feature.tab.settings.dialog.nickname.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.identity.NicknameCheck

internal interface EditNicknameStore :
    Store<EditNicknameStore.Intent, EditNicknameStore.State, EditNicknameStore.Label> {

    sealed interface Intent {
        /** Cut at the byte limit, at the last whole character. */
        data class ChangeText(val text: String) : Intent
        data object Save : Intent
    }

    data class State(
        val text: String,
        val error: NicknameCheck? = null,
        /** The last Save could not be stored; the text is still here. */
        val notSaved: Boolean = false,
    )

    sealed interface Msg {
        data class TextChanged(val text: String) : Msg
        data class Invalid(val reason: NicknameCheck) : Msg
        data object NotSaved : Msg
    }

    sealed interface Label {
        /** The new nickname is stored; the dialog closes. */
        data object Saved : Label
    }
}
