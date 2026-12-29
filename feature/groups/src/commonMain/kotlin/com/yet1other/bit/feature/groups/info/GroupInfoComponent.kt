package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent
import com.yet1other.bit.feature.groups.invite.InviteComponent
import kotlinx.coroutines.flow.Flow

/**
 * The page of a group you are in (ADR-061): its name, how many are in reach, Mute and Leave, and the members, the creator first. Its creator
 * also adds, removes and renames. A tap on a member opens what a tap on an author opens. When the group ends for you, the page closes.
 */
interface GroupInfoComponent : BackHandlerOwner {
    val model: Value<Model>

    val menuSlot: Value<ChildSlot<*, MemberMenu>>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** "Add members", over the page. */
    val pageSlot: Value<ChildSlot<*, InviteComponent>>

    /** Shown once each; dropped when nobody collects them. */
    val notices: Flow<Notice>

    fun onBackClicked()

    fun onMuteClicked()

    fun onAddClicked()

    fun onRenameClicked()

    fun onLeaveClicked()

    fun onMemberClicked(id: PeerId)

    data class Model(
        /** Empty until the group is read. */
        val name: String,
        val colorIndex: Int?,
        /** You included. */
        val members: Int,
        val reachable: Int,
        val muted: Boolean,
        /** You made it: Add members, Rename and Remove. */
        val yours: Boolean,
        /** Nobody fits in any more. */
        val full: Boolean,
        val people: List<Member>,
    )

    data class Member(
        val id: PeerId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val blocked: Boolean,
        /** Opens nothing. */
        val you: Boolean,
        val creator: Boolean,
        /** False: the invitation is open. */
        val joined: Boolean,
        val reachable: Boolean,
    )

    /** [member]: whose row it opens at. */
    class MemberMenu(val member: PeerId, val component: MemberMenuComponent)

    sealed interface Dialog {
        class Rename(val component: RenameGroupComponent) : Dialog
        class Remove(val component: RemoveMemberComponent) : Dialog
        class Block(val component: BlockPeerComponent) : Dialog
    }

    enum class Notice {
        NotSaved,

        /** The group is not yours any more, or the change is not possible in it. */
        NotPossible,

        /** There can be no private chat with them, or it could not be made. */
        NoPrivateChat,
    }

    sealed interface Output {
        data object Back : Output

        /** The profile of the person of this private chat. */
        data class OpenProfile(val chat: ChatId) : Output

        data class OpenChat(val chat: ChatId) : Output

        /** The parent asks. */
        data object Leave : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, group: ChatId, onOutput: (Output) -> Unit): GroupInfoComponent
    }
}
