package com.yet1other.bit.feature.tab.settings.page.privacy.verified

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/**
 * The page Verified people (ADR-013): each with the day, or "No verified peers yet." A tap opens the profile, where the
 * verification can be removed.
 */
interface VerifiedPeersComponent : BackHandlerOwner {
    /** The newest first. */
    val model: Value<Model>

    /** A profile that did not open: the phone could not store its chat. */
    val notSaved: Flow<Unit>

    /** The camera, for one more person; over the whole page. */
    val pageSlot: Value<ChildSlot<*, QrCodeComponent>>

    fun onPeerClicked(peer: PeerId)

    fun onVerifySomebodyClicked()

    /** The QR page opens in the other pane: it goes here. */
    fun closeQrCode()

    fun onBackClicked()

    /** [peers] is null until they are loaded. */
    data class Model(val peers: List<Item>?)

    data class Item(
        val peer: PeerId,
        val name: PeerName,
        val initial: String,
        val avatar: Avatar,
        /** "Verified 25 Dec". */
        val since: LocalDate,
    )

    sealed interface Output {
        data object Back : Output

        /** The QR page opens here, so it must not stay in the other pane. */
        data object OpeningQrCode : Output

        data class OpenProfile(val chat: ChatId) : Output

        /** "Message" on the result of a scan. */
        data class OpenChat(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): VerifiedPeersComponent
    }
}
