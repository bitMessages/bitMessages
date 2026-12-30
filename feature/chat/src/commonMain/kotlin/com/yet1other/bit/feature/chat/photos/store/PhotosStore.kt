package com.yet1other.bit.feature.chat.photos.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits

internal interface PhotosStore : Store<PhotosStore.Intent, PhotosStore.State, PhotosStore.Label> {

    sealed interface Intent {
        data class Remove(val key: String) : Intent

        data class ChangeCaption(val caption: String) : Intent

        data object Send : Intent
    }

    data class State(
        val photos: List<Chosen>,
        val leftOut: Boolean,
        val caption: String = "",
        val sending: Boolean = false,
        val notSent: Boolean = false,
    ) {
        /** Those that go. */
        val ready: List<Photo>
            get() = photos.mapNotNull { (it.result as? Result.Ready)?.photo }

        val canSend: Boolean
            get() =
                !sending &&
                    ready.isNotEmpty() &&
                    photos.none { it.result == null } &&
                    caption.trim().encodeToByteArray().size <= PhotoLimits.MAX_CAPTION_BYTES

        override fun toString(): String = "State(${photos.size} photos)"
    }

    /** [result] null: on its way through the encoder. */
    data class Chosen(val key: String, val result: Result? = null)

    sealed interface Result {
        class Ready(val photo: Photo) : Result

        data object Unreadable : Result
    }

    sealed interface Action {
        data object Prepare : Action
    }

    sealed interface Msg {
        data class Prepared(val key: String, val result: Result) : Msg

        data class Removed(val key: String) : Msg

        data class CaptionChanged(val caption: String) : Msg {
            override fun toString(): String = "CaptionChanged(***)"
        }

        data object Sending : Msg

        data object NotSent : Msg
    }

    sealed interface Label {
        data object Sent : Label

        /** The last photo was taken out. */
        data object Empty : Label
    }
}
