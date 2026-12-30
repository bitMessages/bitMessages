package com.yet1other.bit.feature.avatar

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind

/** For Compose previews and UI tests: [avatar] chosen, [default] made from the key. */
class PreviewAvatarPickerComponent(
    avatar: Avatar = Avatar.Shape(index = 57, color = 6),
    default: Avatar = avatar,
    nickname: String = "Ruslan",
    owner: AvatarPickerComponent.Owner = AvatarPickerComponent.Owner.You,
    private val onOutput: (AvatarPickerComponent.Output) -> Unit = {},
) : AvatarPickerComponent {
    override val model: Value<AvatarPickerComponent.Model> =
        MutableValue(
            AvatarPickerComponent.Model(
                nickname,
                avatarInitial(nickname),
                avatar,
                isDefault = avatar == default,
                owner,
            ),
        )

    override fun onKindClicked(kind: Kind) = Unit

    override fun onColorClicked(color: Int) = Unit

    override fun onPictureClicked(index: Int) = Unit

    override fun onShuffleClicked() = Unit

    override fun onUseDefaultClicked() = Unit

    override fun onSaveClicked() = onOutput(AvatarPickerComponent.Output.Chosen(model.value.avatar))

    override fun onDismissed() = onOutput(AvatarPickerComponent.Output.Dismissed)
}
