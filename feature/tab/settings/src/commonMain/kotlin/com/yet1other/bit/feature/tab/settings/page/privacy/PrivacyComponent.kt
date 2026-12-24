package com.yet1other.bit.feature.tab.settings.page.privacy

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.settings.page.PeerItem
import com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.BlockedPeersComponent
import kotlinx.coroutines.flow.Flow

/**
 * C10 Privacy and security: Read receipts and Typing indicator (switches, both ways), Blocked peers (opens the list
 * dialog), Verified peers (each opens the profile), and in the Emergency wipe group "Also erase Saved messages" (C16).
 *
 * The Default has the two switches; blocking and verification come with M5, so it leaves [Model.blocked] null and
 * [Model.verified] empty. [PreviewPrivacyComponent] draws the whole design.
 */
interface PrivacyComponent {
    val model: Value<Model>

    /** A choice the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    fun onReadReceiptsToggled()

    fun onTypingIndicatorToggled()

    /** "Also erase Saved messages": on, an emergency wipe erases them with the chats; off, it keeps them. */
    fun onEraseSavedToggled()

    fun onBlockedClicked()

    fun onVerifiedPeerClicked(chat: ChatId)

    fun onBackClicked()

    fun onDialogDismissed()

    data class Model(
        val readReceipts: Boolean,
        val typingIndicator: Boolean,
        /** On by default (C16). */
        val eraseSaved: Boolean,
        /** The Blocked peers row: "1 peer" or "None"; null: no row (blocking comes with M5). */
        val blocked: Int?,
        val verified: List<PeerItem>,
    )

    sealed interface Dialog {
        class Blocked(val component: BlockedPeersComponent) : Dialog
    }

    sealed interface Output {
        data object Back : Output
        data class OpenProfile(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): PrivacyComponent
    }
}
