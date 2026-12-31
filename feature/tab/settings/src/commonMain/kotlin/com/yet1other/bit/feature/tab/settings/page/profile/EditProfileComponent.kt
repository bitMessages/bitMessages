package com.yet1other.bit.feature.tab.settings.page.profile

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent

/**
 * Edit profile (Profile-new board), a full page: the avatar and the name, stored together by Save, and what your key
 * shows of you. The field stops at 32 bytes (a paste is cut at the last whole character). Back with changes asks first.
 * The status line comes after the beta.
 */
interface EditProfileComponent : BackHandlerOwner {
    val model: Value<Model>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    /** A page over this one. */
    val pageSlot: Value<ChildSlot<*, FullPage>>

    fun onNameChanged(text: String)

    fun onAvatarClicked()

    fun onSaveClicked()

    fun onMyQrCodeClicked()

    /** The QR page opens in the other pane: it goes here. */
    fun closeQrCode()

    /** Asks first when there are changes. */
    fun onBackClicked()

    /** In the question: leave without them. */
    fun onDiscardClicked()

    /** The question is closed: keep editing. */
    fun onDialogDismissed()

    data class Model(
        val name: String,
        /** What an avatar of the kind Letter shows. */
        val initial: String,
        /** Null until the identity is read. */
        val avatar: Avatar?,
        /** Why the name cannot be saved; null when it can. */
        val error: NicknameCheck?,
        /** Characters that still fit; null below 80% of the limit. */
        val left: Int?,
        val canSave: Boolean,
        /** What the phone could not store the last time; Save tries again. */
        val notSaved: NotSaved?,
        /** "A1B2": tells you apart from others with your name. */
        val code: String,
        /** 8 groups of 4 hex digits. */
        val fingerprint: String,
    ) {
        /** The name is the user's own: never in a log. */
        override fun toString(): String = "Model(***)"
    }

    enum class NotSaved {
        /** The old name is still in use. */
        Name,

        /** The old avatar is still in use, the name is stored. */
        Avatar,
    }

    sealed interface Dialog {
        data object DiscardChanges : Dialog
    }

    sealed interface Sheet {
        class AvatarPicker(val component: AvatarPickerComponent) : Sheet
    }

    sealed interface FullPage {
        class QrCode(val component: QrCodeComponent) : FullPage
    }

    sealed interface Output {
        /** Saved, or left without changes. */
        data object Closed : Output

        /** The QR page opens here, so it must not stay in the other pane. */
        data object OpeningQrCode : Output

        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): EditProfileComponent
    }
}
