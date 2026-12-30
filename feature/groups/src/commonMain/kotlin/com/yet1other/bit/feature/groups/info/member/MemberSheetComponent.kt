package com.yet1other.bit.feature.groups.info.member

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member

/**
 * What a tap on a member opens: who they are, what a tap on an author in a chat offers, and Remove for the creator of
 * the group.
 */
interface MemberSheetComponent {
    val model: Value<Model>

    fun onItemClicked(item: Item)

    fun onDismissed()

    /** [member]: as they were when it opened. */
    data class Model(val member: Member, val items: List<Item>)

    enum class Item {
        /** Not for somebody who has not joined: the invitation is what they have to answer first. */
        MessagePrivately,
        ViewProfile,
        Block,
        Unblock,

        /** "Remove from group". */
        Remove,

        /** Remove for somebody who has not answered yet. */
        CancelInvitation,
    }

    sealed interface Output {
        data class ItemClicked(val item: Item) : Output

        data object Dismissed : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            model: Model,
            onOutput: (Output) -> Unit,
        ): MemberSheetComponent
    }
}
