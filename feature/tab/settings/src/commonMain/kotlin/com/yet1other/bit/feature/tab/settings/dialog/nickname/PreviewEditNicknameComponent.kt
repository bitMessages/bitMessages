package com.yet1other.bit.feature.tab.settings.dialog.nickname

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.identity.NicknameCheck

/** For Compose previews and UI tests. [left]: the counter ("2 left" for "Мариам Беридзе"). */
class PreviewEditNicknameComponent(
    text: String = "Ruslan",
    error: NicknameCheck? = null,
    left: Int? = null,
) : EditNicknameComponent {
    override val model: Value<EditNicknameComponent.Model> =
        MutableValue(EditNicknameComponent.Model(text, error, left))

    override fun onTextChanged(text: String) = Unit
    override fun onSaveClicked() = Unit
    override fun onCancelClicked() = Unit
}
