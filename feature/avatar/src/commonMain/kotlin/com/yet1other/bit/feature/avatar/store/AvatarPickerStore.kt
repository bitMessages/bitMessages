package com.yet1other.bit.feature.avatar.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Owner

internal interface AvatarPickerStore : Store<AvatarPickerStore.Intent, AvatarPickerStore.State, Nothing> {

    sealed interface Intent {
        data class ChooseKind(val kind: Kind) : Intent

        data class ChooseColor(val color: Int) : Intent

        data class ChoosePicture(val index: Int) : Intent

        data object Shuffle : Intent

        data object UseDefault : Intent
    }

    /** [shape] and [emoji] stay while another kind is shown, so a look at the other tabs loses nothing. */
    data class State(
        val nickname: String,
        val default: Avatar,
        val kind: Kind,
        val shape: Int,
        val emoji: Int,
        val color: Int,
        val owner: Owner = Owner.You,
    ) {
        val avatar: Avatar
            get() =
                when (kind) {
                    Kind.Shape -> Avatar.Shape(shape, color)
                    Kind.Emoji -> Avatar.Emoji(emoji, color)
                    Kind.Letter -> Avatar.Letter(color)
                }
    }

    sealed interface Msg {
        data class KindChosen(val kind: Kind) : Msg

        data class ColorChosen(val color: Int) : Msg

        data class PictureChosen(val index: Int) : Msg

        data class AvatarChosen(val avatar: Avatar) : Msg
    }
}
