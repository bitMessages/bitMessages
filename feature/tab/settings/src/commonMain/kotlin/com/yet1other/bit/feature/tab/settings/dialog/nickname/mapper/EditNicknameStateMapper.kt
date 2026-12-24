package com.yet1other.bit.feature.tab.settings.dialog.nickname.mapper

import com.yet1other.bit.feature.tab.settings.dialog.nickname.EditNicknameComponent
import com.yet1other.bit.feature.tab.settings.dialog.nickname.store.EditNicknameStore
import com.yet1other.bit.feature.tab.settings.dialog.nickname.store.NicknameLimit

internal fun EditNicknameStore.State.toModel() = EditNicknameComponent.Model(
    text = text,
    error = error,
    notSaved = notSaved,
    left = NicknameLimit.left(text),
)
