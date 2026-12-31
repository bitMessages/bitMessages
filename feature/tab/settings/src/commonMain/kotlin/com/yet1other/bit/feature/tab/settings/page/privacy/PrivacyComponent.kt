package com.yet1other.bit.feature.tab.settings.page.privacy

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import kotlinx.coroutines.flow.Flow

/**
 * C10 Privacy and security (Settings7 board): the pages Verified people and Blocked people, what others see (Read
 * receipts and Typing indicator work both ways), what is encrypted, and for the emergency wipe "Also erase Saved
 * messages" (C16).
 */
interface PrivacyComponent : BackHandlerOwner {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    /** Over the whole page. */
    val pageSlot: Value<ChildSlot<*, FullPage>>

    fun onReadReceiptsToggled()

    fun onTypingIndicatorToggled()

    /** "Also erase Saved messages": on, an emergency wipe erases them with the chats; off, it keeps them. */
    fun onEraseSavedToggled()

    fun onBlockedClicked()

    fun onVerifiedClicked()

    /** "Name and avatar". */
    fun onEditProfileClicked()

    fun onBackClicked()

    /** The other pane opens [page]: it goes here. */
    fun close(page: OwnPage)

    data class Model(
        val readReceipts: Boolean,
        val typingIndicator: Boolean,
        /** On by default (C16). */
        val eraseSaved: Boolean,
        /** Null until it is known. */
        val blocked: Int?,
        /** Null until it is known. */
        val verified: Int?,
    )

    sealed interface FullPage {
        class Blocked(val component: BlockedPeersComponent) : FullPage

        class Verified(val component: VerifiedPeersComponent) : FullPage

        class EditProfile(val component: EditProfileComponent) : FullPage
    }

    sealed interface Output {
        data object Back : Output

        data class OpenProfile(val chat: ChatId) : Output

        data class OpenChat(val chat: ChatId) : Output

        /** [page] opens here, so it must not stay in the other pane. */
        data class Opening(val page: OwnPage) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): PrivacyComponent
    }
}
