package com.yet1other.bit.feature.avatar.mapper

import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.store.AvatarPickerStore

internal fun AvatarPickerStore.State.toModel() =
    AvatarPickerComponent.Model(
        nickname = nickname,
        initial = avatarInitial(nickname),
        avatar = avatar,
        isDefault = avatar == default,
        owner = owner,
    )
