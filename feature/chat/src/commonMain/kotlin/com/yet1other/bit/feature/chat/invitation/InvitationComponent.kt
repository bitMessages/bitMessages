package com.yet1other.bit.feature.chat.invitation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import kotlinx.coroutines.flow.Flow

/**
 * An invitation to a group (ADR-061), in place of its chat: the name, who invites and who is in it, Join and Decline. Joined, the chat takes
 * its place; declined, the chat is gone from this phone. Who had been in the group before keeps the old chat, closed as after the removal.
 */
interface InvitationComponent {
    val model: Value<Model>

    /** The phone could not store the answer: nothing changed. */
    val notSaved: Flow<Unit>

    fun onJoinClicked()

    fun onDeclineClicked()

    /** "Block Sam", [Model.inviter]: the chat asks, and the invitation goes with a yes. */
    fun onBlockClicked()

    /** Leaves the chat; the only thing to do once it is [Model.gone]. */
    fun onCloseClicked()

    data class Model(
        /** Empty until the group is read. */
        val name: String,
        val colorIndex: Int?,
        /** The creator; only they invite. */
        val inviter: Person?,
        /** Everybody but you and [inviter]. */
        val others: List<Person>,
        /** Everybody but you. */
        val members: Int,
        /** An answer is on its way. */
        val answering: Boolean = false,
        /** It was taken back: nothing is left to answer. */
        val gone: Boolean = false,
    )

    data class Person(val id: PeerId, val name: PeerName, val avatar: Avatar, val verified: Boolean, val joined: Boolean)

    sealed interface Output {
        /** Declined, or closed after it was taken back. */
        data object Closed : Output

        data class Block(val person: Person) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, chat: ChatId, onOutput: (Output) -> Unit): InvitationComponent
    }
}
