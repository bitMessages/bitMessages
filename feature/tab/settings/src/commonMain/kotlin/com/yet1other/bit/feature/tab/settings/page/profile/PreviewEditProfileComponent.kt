package com.yet1other.bit.feature.tab.settings.page.profile

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.FullPage
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Model
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Sheet

/** For Compose previews and UI tests. */
class PreviewEditProfileComponent(
    name: String = "Alex",
    error: NicknameCheck? = null,
    left: Int? = null,
    canSave: Boolean = false,
    notSaved: EditProfileComponent.NotSaved? = null,
    dialog: Dialog? = null,
) : EditProfileComponent {
    override val backHandler: BackHandler = BackDispatcher()

    override val model: Value<Model> =
        MutableValue(
            Model(
                name = name,
                initial = avatarInitial(name),
                avatar = Avatar.Shape(3, 9),
                error = error,
                left = left,
                canSave = canSave,
                notSaved = notSaved,
                code = "3F2A",
                fingerprint = "3F2A 9C1E 77B0 D45A 0E8C 21F7 B9A3 6D0C",
            ),
        )

    override val dialogSlot: Value<ChildSlot<*, Dialog>> =
        MutableValue(ChildSlot<Any, Dialog>(dialog?.let { Child.Created(configuration = it, instance = it) }))
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = MutableValue(ChildSlot<Any, Sheet>(null))
    override val pageSlot: Value<ChildSlot<*, FullPage>> = MutableValue(ChildSlot<Any, FullPage>(null))

    override fun onNameChanged(text: String) = Unit

    override fun onAvatarClicked() = Unit

    override fun onSaveClicked() = Unit

    override fun onMyQrCodeClicked() = Unit

    override fun closeQrCode() = Unit

    override fun onBackClicked() = Unit

    override fun onDiscardClicked() = Unit

    override fun onDialogDismissed() = Unit
}
