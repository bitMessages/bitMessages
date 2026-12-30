package com.yet1other.bit.feature.groups.invitation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import kotlinx.coroutines.flow.Flow

/**
 * An invitation to a group (ADR-061), a sheet over the chat list: the group, who asks, Join and Decline. Closed without
 * an answer it stays open in the list. Declined, the chat is gone from this phone; who had been in the group before
 * keeps the old chat, closed as after the removal.
 */
interface InvitationComponent {
    val model: Value<Model>

    /** The phone could not store the answer, or the block: nothing changed. */
    val notSaved: Flow<Unit>

    /** "Block Sam?" Somebody unknown has no profile here to block them from. */
    val dialogSlot: Value<ChildSlot<*, BlockPeerComponent>>

    fun onJoinClicked()

    fun onDeclineClicked()

    /** Asks first; blocking them ends their invitations. */
    fun onBlockClicked()

    /**
     * Close, a drag, the scrim or back: no answer. While one is being stored it waits for that, and what came of it
     * ends the sheet.
     */
    fun onCloseClicked()

    data class Model(
        /** Empty until the group is read. */
        val name: String = "",
        val avatar: Avatar? = null,
        /** Who are in it now, without those who have not answered. */
        val members: Int = 0,
        /** The creator; only they invite. */
        val inviter: Person? = null,
        /** An answer is on its way. */
        val answering: Boolean = false,
        /** It was taken back: nothing is left to answer. */
        val gone: Boolean = false,
    )

    data class Person(val id: PeerId, val name: PeerName, val avatar: Avatar, val verified: Boolean)

    sealed interface Output {
        /** The chat has the group now. */
        data object Joined : Output

        /** Declined, blocked or left without an answer. */
        data object Closed : Output

        /** The answer could not be stored, and the sheet was closed before it could say so. */
        data object NotSaved : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            onOutput: (Output) -> Unit,
        ): InvitationComponent
    }
}
