package com.yet1other.bit.feature.tab.settings.sheet.photo

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests. [hasPhoto]: the sheet offers Remove photo too. */
class PreviewProfilePhotoComponent(hasPhoto: Boolean = false) : ProfilePhotoComponent {
    override val model: Value<ProfilePhotoComponent.Model> =
        MutableValue(ProfilePhotoComponent.Model(hasPhoto = hasPhoto, canTakePhoto = true))

    override fun onTakePhotoClicked() = Unit

    override fun onChooseFromGalleryClicked() = Unit

    override fun onRemovePhotoClicked() = Unit
}
