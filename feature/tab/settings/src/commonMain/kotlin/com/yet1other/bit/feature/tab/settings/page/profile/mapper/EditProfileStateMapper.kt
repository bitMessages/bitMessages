package com.yet1other.bit.feature.tab.settings.page.profile.mapper

import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.feature.tab.settings.name
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore
import com.yet1other.bit.feature.tab.settings.page.profile.store.NicknameLimit

internal fun EditProfileStore.State.toModel(): EditProfileComponent.Model {
    val error = Nickname.check(shownName).takeIf { identity != null && it !is NicknameCheck.Valid }
    return EditProfileComponent.Model(
        name = shownName,
        initial = avatarInitial(shownName),
        avatar = shownAvatar,
        error = error,
        left = NicknameLimit.left(shownName),
        canSave = changed && error == null && !saving,
        notSaved = notSaved,
        code = identity?.name?.code.orEmpty(),
        fingerprint = identity?.keys?.fingerprint.orEmpty(),
    )
}
