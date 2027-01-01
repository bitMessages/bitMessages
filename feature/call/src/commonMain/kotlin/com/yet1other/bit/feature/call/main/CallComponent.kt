package com.yet1other.bit.feature.call.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.start.StartCallComponent
import kotlinx.coroutines.flow.StateFlow

/**
 * The call of this phone (ADR-065), over the whole app: a page, or a strip on top with a tile that floats, while the
 * user is somewhere else. The root keeps it in a slot for as long as there is a call, and for what the page says after
 * it. It comes and goes with the call and not with a tap.
 */
interface CallComponent : BackHandlerOwner {
    val model: Value<Model>

    /** How loud the others are now, 0 to 1. Not in [model]: it changes many times a second. */
    val loudness: StateFlow<Float>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    /** The page goes, and the strip and the tile come. */
    fun onMinimizeClicked()

    /** The strip or the tile. */
    fun onOpenClicked()

    /** The tile was thrown off the screen: the strip stays. */
    fun onTileDropped()

    /** Asks for the microphone when it was never asked. */
    fun onAcceptClicked()

    /** Decline, Cancel or End, whichever the call has now. */
    fun onHangUpClicked()

    fun onMuteClicked()

    fun onSpeakerClicked()

    /** The chat with them. An incoming call is declined first: "Reply with a message". */
    fun onChatClicked()

    /** Once it is over. */
    fun onCallAgainClicked()

    /** Once it is over: the chat with them, with the recorder on. */
    fun onVoiceMessageClicked()

    /** Once it is over. */
    fun onCloseClicked()

    data class Model(
        /** Null for the moment until it is read; nothing shows then. */
        val call: Call? = null,
        val peer: Peer? = null,
        /** How long they talk, or talked. */
        val seconds: Int = 0,
        /** The page is open; else the strip, and the tile with [hasTile]. */
        val isOpen: Boolean = true,
        val hasTile: Boolean = true,
    )

    sealed interface Sheet {
        class Question(val component: CallQuestionComponent) : Sheet

        /** Calling again. */
        class Start(val component: StartCallComponent) : Sheet
    }

    sealed interface Output {
        /** The chat [id] goes in front, [withRecorder] for a voice message. */
        data class OpenChat(val id: ChatId, val withRecorder: Boolean) : Output
    }

    fun interface Factory {
        /** [id]: of the [Call] to show. */
        operator fun invoke(componentContext: ComponentContext, id: Long, onOutput: (Output) -> Unit): CallComponent
    }
}
