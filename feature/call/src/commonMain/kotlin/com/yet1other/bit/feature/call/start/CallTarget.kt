package com.yet1other.bit.feature.call.start

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId

/** What a tap on a call button calls. */
sealed interface CallTarget {
    data class Person(val peer: PeerId) : CallTarget

    /** Joins the call that goes on in [chat], and else starts one. */
    data class Group(val chat: ChatId) : CallTarget

    /** The call of the Live area, to listen first. */
    data object Live : CallTarget
}
