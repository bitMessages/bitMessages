package com.yet1other.bit.feature.call.live.person

import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Peer

/** The sheet of somebody who speaks in the Live call, or did before. The call keeps it in its slot of sheets. */
interface LivePersonComponent {
    val model: Value<Model>

    fun onMuteClicked()

    /** "Write a message": the private chat with them. */
    fun onChatClicked()

    fun onBlockClicked()

    fun onDismissed()

    data class Model(
        /** Null for the moment until it is read. */
        val peer: Peer? = null,
        /** The user does not hear them. */
        val isMuted: Boolean = false,
        /** What the phone could not do for the user. */
        val failure: Failure? = null,
    )

    enum class Failure {
        Chat,
        Block,
    }
}
