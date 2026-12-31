package com.yet1other.bit.feature.chat.viewer.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey

internal interface PhotoViewerStore : Store<PhotoViewerStore.Intent, PhotoViewerStore.State, PhotoViewerStore.Label> {

    sealed interface Intent {
        data class Show(val key: MessageKey) : Intent

        data object Save : Intent

        data object Share : Intent
    }

    data class State(val photos: List<ChatMessage>, val current: MessageKey, val busy: Boolean = false) {
        override fun toString(): String = "State(${photos.size} photos)"
    }

    sealed interface Label {
        /** The last photo is gone. */
        data object Empty : Label

        data object Saved : Label

        data object SaveNotAllowed : Label

        data object SaveFailed : Label

        class Share(val path: String) : Label

        data object ShareFailed : Label
    }

    sealed interface Action {
        data object Watch : Action
    }

    sealed interface Msg {
        class Photos(val photos: List<ChatMessage>, val current: MessageKey) : Msg

        data class Shown(val key: MessageKey) : Msg

        data class Busy(val on: Boolean) : Msg
    }
}
