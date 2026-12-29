package com.yet1other.bit.feature.groups.info.member

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.PeerName

/** What a tap on a member opens: as for an author in a chat, and Remove for the creator of the group. */
interface MemberMenuComponent {
    val model: Value<Model>

    fun onItemClicked(item: Item)

    fun onDismissed()

    data class Model(val name: PeerName, val items: List<Item>)

    enum class Item {
        ViewProfile, MessagePrivately,

        /** "Remove from the group". */
        Remove,

        /** Remove for somebody who has not answered yet: "Take back the invitation". */
        TakeBack,
        Block, Unblock,
    }

    sealed interface Output {
        data class ItemClicked(val item: Item) : Output
        data object Dismissed : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, name: PeerName, items: List<Item>, onOutput: (Output) -> Unit): MemberMenuComponent
    }
}
