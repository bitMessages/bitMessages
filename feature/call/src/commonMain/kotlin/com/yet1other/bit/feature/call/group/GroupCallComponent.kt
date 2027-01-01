package com.yet1other.bit.feature.call.group

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlinx.coroutines.flow.StateFlow

/**
 * The call of a group that this phone is in (ADR-065): a page with everybody in it, or a strip and a tile, as
 * [com.yet1other.bit.feature.call.main.CallComponent]. The root keeps it in the same slot.
 */
interface GroupCallComponent : BackHandlerOwner {
    val model: Value<Model>

    /** The [Person.place] of everybody who speaks. Not in [model]: it changes many times a minute. */
    val speaking: StateFlow<Set<Int>>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    fun onMinimizeClicked()

    fun onOpenClicked()

    fun onTileDropped()

    /** The phone that hosts asks first when somebody else is there: it ends for everyone. */
    fun onLeaveClicked()

    fun onMuteClicked()

    fun onSpeakerClicked()

    /** The chat of the group. */
    fun onChatClicked()

    /** Once it is over: "Try again", "Start a new call". */
    fun onAgainClicked()

    /** Once it is over. */
    fun onCloseClicked()

    data class Model(
        /** Null for the moment until it is read; nothing shows then. */
        val call: GroupCall? = null,
        val name: String = "",
        val avatar: Avatar? = null,
        /** In the order they came, and this phone last. */
        val people: List<Person> = emptyList(),
        /** Whose phone connects everybody; null: this one, or not read yet. Known before [people] are. */
        val host: PeerName? = null,
        /** How long this phone is in it, or was. */
        val seconds: Int = 0,
        val isOpen: Boolean = true,
        val hasTile: Boolean = true,
    ) {
        /** Without the name: logs may print it. */
        override fun toString(): String = "Model(call=$call, seconds=$seconds, isOpen=$isOpen)"
    }

    data class Person(val place: Int, val peer: Peer, val isYou: Boolean, val isHost: Boolean)

    sealed interface Sheet {
        class Question(val component: CallQuestionComponent) : Sheet

        /** [onAgainClicked]. */
        class Start(val component: StartCallComponent) : Sheet
    }

    sealed interface Output {
        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        /** [id]: of the [GroupCall] to show. */
        operator fun invoke(
            componentContext: ComponentContext,
            id: Long,
            onOutput: (Output) -> Unit,
        ): GroupCallComponent
    }
}
