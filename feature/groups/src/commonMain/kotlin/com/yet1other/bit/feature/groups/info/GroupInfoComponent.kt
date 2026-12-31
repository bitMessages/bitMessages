package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.person.PersonReach
import kotlinx.coroutines.flow.Flow

/**
 * The page of a group you are in (ADR-061): its avatar and name, how many are in this area, Mute and Search, the open
 * invitations, and the members by whether they are in this area. Its creator also adds and removes people and edits the
 * name and the avatar; what somebody else cannot do is not there for them. When the group ends for you, the page
 * closes.
 */
interface GroupInfoComponent {
    val model: Value<Model>

    val sheetSlot: Value<ChildSlot<*, Sheet>>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** Shown once each; dropped when nobody collects them. */
    val notices: Flow<Notice>

    fun onBackClicked()

    fun onMuteClicked()

    fun onSearchClicked()

    fun onAddClicked()

    fun onEditClicked()

    /** The avatar of the page: the creator changes it. */
    fun onAvatarClicked()

    fun onLeaveClicked()

    fun onMemberClicked(id: PeerId)

    data class Model(
        /** Empty until the group is read. */
        val name: String,
        val avatar: Avatar?,
        /** Those who have joined, you included. */
        val members: Int,
        val muted: Boolean,
        /** You made it. */
        val yours: Boolean,
        /** Nobody fits in any more. */
        val full: Boolean,
        /** They made it and left: nobody can be added or removed any more. */
        val creatorWhoLeft: PeerName?,
        val invited: List<Member>,
        val you: Member?,
        val inArea: List<Member>,
        val outOfRange: List<Member>,
    ) {
        val canAdd
            get() = yours && !full
    }

    data class Member(
        val id: PeerId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val blocked: Boolean,
        val creator: Boolean,
        val state: State,
    ) {
        val near
            get() = state == State.Joined(PersonReach.Nearby)

        sealed interface State {
            data class Joined(val reach: PersonReach) : State

            /** [arrived]: their phone has the invitation. Null: only the creator's phone knows. */
            data class Invited(val arrived: Boolean?) : State
        }
    }

    sealed interface Sheet {
        class Member(val component: MemberSheetComponent) : Sheet

        class Edit(val component: EditGroupComponent) : Sheet

        /** "Add people". */
        class Add(val component: GroupPeopleComponent) : Sheet
    }

    sealed interface Dialog {
        class Remove(val component: RemoveMemberComponent) : Dialog

        class Block(val component: BlockPeerComponent) : Dialog
    }

    sealed interface Notice {
        data object Changed : Notice

        data object AvatarChanged : Notice

        data class Invited(val people: List<PeerName>) : Notice

        data class Removed(val name: PeerName) : Notice

        data object InvitationCancelled : Notice

        data object NotSaved : Notice

        /** The group is not yours any more, or the change is not possible in it. */
        data object NotPossible : Notice

        /** There can be no private chat with them, or it could not be made. */
        data object NoPrivateChat : Notice
    }

    sealed interface Output {
        data object Back : Output

        /** The search of the group's chat. */
        data object Search : Output

        /** The profile of the person of this private chat. */
        data class OpenProfile(val chat: ChatId) : Output

        data class OpenChat(val chat: ChatId) : Output

        /** The parent asks. */
        data object Leave : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId,
            onOutput: (Output) -> Unit,
        ): GroupInfoComponent
    }
}
