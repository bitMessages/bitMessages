package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.MemberMenu
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.invite.PreviewInviteComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: "Camp B", [yours] or Sam's. */
class PreviewGroupInfoComponent(yours: Boolean = true, private val onOutput: (Output) -> Unit = {}) : GroupInfoComponent {

    private val state = MutableValue(
        GroupInfoComponent.Model(
            name = "Camp B",
            avatar = Avatar.Shape(index = 24, color = 3),
            members = 4,
            reachable = 1,
            muted = false,
            yours = yours,
            full = false,
            people = listOf(
                person("Sam", 0x7C41, you = yours, creator = true, reachable = true),
                person("Alex", 0xB71C, verified = true),
                person("Nino", 0x3F2A, joined = false),
                person("Dato", 0x56B0, you = !yours),
            ),
        ),
    )
    override val model: Value<GroupInfoComponent.Model> = state
    override val menuSlot: Value<ChildSlot<*, MemberMenu>> = MutableValue(ChildSlot<Any, MemberMenu>())
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = MutableValue(ChildSlot<Any, Dialog>())
    private val pages = MutableValue(ChildSlot<Any, InviteComponent>())
    override val pageSlot: Value<ChildSlot<*, InviteComponent>> = pages
    override val notices: Flow<Notice> = emptyFlow()
    override val backHandler: BackDispatcher = BackDispatcher()

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onMuteClicked() {
        state.value = state.value.copy(muted = !state.value.muted)
    }

    override fun onAddClicked() {
        val page = PreviewInviteComponent(isNew = false) { pages.value = ChildSlot() }
        pages.value = ChildSlot(Child.Created(configuration = Unit, instance = page))
    }

    override fun onRenameClicked() = Unit
    override fun onLeaveClicked() = onOutput(Output.Leave)
    override fun onMemberClicked(id: PeerId) = Unit

    private fun person(
        nickname: String,
        code: Long,
        you: Boolean = false,
        creator: Boolean = false,
        joined: Boolean = true,
        reachable: Boolean = false,
        verified: Boolean = false,
    ): Member {
        val id = PeerId(code shl 48)
        val avatar = Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex)
        return Member(id, PeerName(nickname, id.code), avatar, verified, blocked = false, you, creator, joined, reachable)
    }
}
