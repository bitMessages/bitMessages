package com.yet1other.bit.feature.call.question

import com.yet1other.bit.domain.peer.model.PeerName

/** Who a call is with, in the words of a sheet. */
sealed interface CallWith {
    data class Person(val name: PeerName) : CallWith

    data class Group(val name: String) : CallWith {
        override fun toString(): String = "Group(***)"
    }

    /** The Live call, with everybody nearby. */
    data object Live : CallWith
}
