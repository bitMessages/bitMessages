package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.peer.model.PeerName

/** What a chat is called in a list of Settings. */
sealed interface ChatTitle {
    data class Person(val name: PeerName) : ChatTitle

    data class Group(val name: String) : ChatTitle
}
