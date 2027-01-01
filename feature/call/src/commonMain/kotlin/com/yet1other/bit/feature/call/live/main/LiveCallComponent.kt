package com.yet1other.bit.feature.call.live.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.call.live.person.LivePersonComponent
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlinx.coroutines.flow.StateFlow

/**
 * The Live call, which everybody nearby can hear (ADR-065): a page with the one who speaks, or a strip and a tile, as
 * [com.yet1other.bit.feature.call.main.CallComponent]. The root keeps it in the same slot.
 */
interface LiveCallComponent : BackHandlerOwner {
    val model: Value<Model>

    /** How loud the one who speaks is, from 0 to 1. Not in [model]: it changes many times a second. */
    val loudness: StateFlow<Float>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    fun onMinimizeClicked()

    fun onOpenClicked()

    fun onTileDropped()

    fun onLeaveClicked()

    fun onSpeakerClicked()

    /** Asks what it needs first: the warning, once, and the microphone. */
    fun onTalkClicked()

    fun onStopClicked()

    fun onPersonClicked(peer: PeerId)

    /** The Live area. */
    fun onChatClicked()

    /** Once it is over: "Listen again". */
    fun onAgainClicked()

    /** Once it is over. */
    fun onCloseClicked()

    data class Model(
        /** Null for the moment until it is read; nothing shows then. */
        val call: LiveCall? = null,
        /** Of [LiveCallVoice.Theirs]. */
        val talker: Peer? = null,
        /** The latest first. */
        val spokeBefore: List<Peer> = emptyList(),
        /** How long the user listens, or did. */
        val seconds: Int = 0,
        /** Until the turn of the user ends, or until they may speak again. 0: there is nothing to wait for. */
        val secondsLeft: Int = 0,
        val isOpen: Boolean = true,
        val hasTile: Boolean = true,
    )

    sealed interface Sheet {
        class Question(val component: CallQuestionComponent) : Sheet

        /** [onAgainClicked]. */
        class Start(val component: StartCallComponent) : Sheet

        class Person(val component: LivePersonComponent) : Sheet

        class Block(val component: BlockPeerComponent) : Sheet
    }

    sealed interface Output {
        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        /** [id]: of the [LiveCall] to show. */
        operator fun invoke(
            componentContext: ComponentContext,
            id: Long,
            onOutput: (Output) -> Unit,
        ): LiveCallComponent
    }
}
