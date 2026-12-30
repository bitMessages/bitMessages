package com.yet1other.bit.feature.groups.invitation

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Model
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Output
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Person
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: Mariam invites you to "Camp B". */
class PreviewInvitationComponent(
    gone: Boolean = false,
    verified: Boolean = true,
    private val onOutput: (Output) -> Unit = {},
) : InvitationComponent {
    override val model: Value<Model> =
        MutableValue(
            Model(
                name = "Camp B",
                avatar = Avatar.Shape(index = 24, color = 3),
                members = 8,
                inviter = if (verified) person("Mariam", 0x4821, 11, true) else person("Nino", 0x5512, 7, false),
                gone = gone,
            ),
        )
    override val notSaved: Flow<Unit> = emptyFlow()

    private val dialog = MutableValue(ChildSlot<Any, BlockPeerComponent>())
    override val dialogSlot: Value<ChildSlot<*, BlockPeerComponent>> = dialog

    override fun onJoinClicked() = onOutput(Output.Joined)

    override fun onDeclineClicked() = onOutput(Output.Closed)

    override fun onCloseClicked() = onOutput(Output.Closed)

    override fun onBlockClicked() {
        val name = model.value.inviter?.name ?: return
        dialog.value = ChildSlot(Child.Created(Unit, PreviewBlockPeerComponent(name) { dialog.value = ChildSlot() }))
    }

    private fun person(nickname: String, code: Long, avatar: Int, verified: Boolean): Person {
        val id = PeerId(code shl 48)
        return Person(id, PeerName(nickname, id.code), Avatar.Shape(index = avatar, color = id.colorIndex), verified)
    }
}
