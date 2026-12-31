package com.yet1other.bit.feature.avatar

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import kotlinx.serialization.Serializable

/**
 * The avatar picker (AvatarPicker.dc.html, ADR-055 §8): a large preview, Shuffle, the kind (shapes, emoji or the first
 * letter of the nickname), the 28 colours and the pictures of the kind in the chosen colour. Use default goes back to
 * the avatar made from the key.
 *
 * It only chooses. The parent keeps it in its sheet slot and stores [Output.Chosen]: Settings at once, the first launch
 * together with the nickname.
 */
interface AvatarPickerComponent {
    val model: Value<Model>

    /** Another kind in the same colour, with the picture last chosen there. */
    fun onKindClicked(kind: Kind)

    /** [color]: 0..<[Avatar.COLORS]. */
    fun onColorClicked(color: Int)

    /** The shape or the emoji at [index] in its table. Only for those two kinds. */
    fun onPictureClicked(index: Int)

    /** Another picture of the same kind in another colour; for the letter only another colour. */
    fun onShuffleClicked()

    fun onUseDefaultClicked()

    fun onSaveClicked()

    /** Close, Back, or a swipe of the sheet: nothing changes. */
    fun onDismissed()

    enum class Kind {
        Shape,
        Emoji,
        Letter,
    }

    data class Model(
        /** The nickname, or the name of the group. */
        val nickname: String,
        /** What the avatar of the kind Letter shows: the first letter of the nickname, "?" without one. */
        val initial: String,
        val avatar: Avatar,
        /** [avatar] is the one made from the key. */
        val isDefault: Boolean,
        val owner: Owner = Owner.You,
    )

    /** Whose avatar it is: the title and the captions follow it (ADR-061). */
    enum class Owner {
        You,

        /** It has no id yet: its default is the first one picked at random. */
        NewGroup,

        /** Its default is made from its id. */
        Group,
    }

    /** What the picker starts with. Serializable, so a parent can keep it in its slot configuration. */
    @Serializable
    data class Start(
        val nickname: String,
        @Serializable(with = AvatarSerializer::class) val avatar: Avatar,
        /** The avatar made from the key (IdentityKeysView.defaultAvatar), or the one of the group. */
        @Serializable(with = AvatarSerializer::class) val default: Avatar,
        val owner: Owner = Owner.You,
    )

    sealed interface Output {
        /** Save was pressed. */
        data class Chosen(val avatar: Avatar) : Output

        data object Dismissed : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            start: Start,
            onOutput: (Output) -> Unit,
        ): AvatarPickerComponent
    }
}

val Avatar.kind: AvatarPickerComponent.Kind
    get() =
        when (this) {
            is Avatar.Shape -> AvatarPickerComponent.Kind.Shape
            is Avatar.Emoji -> AvatarPickerComponent.Kind.Emoji
            is Avatar.Letter -> AvatarPickerComponent.Kind.Letter
        }
