package com.yet1other.bit.feature.groups.invite

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.groups.invite.InviteComponent.Notice
import com.yet1other.bit.feature.groups.invite.InviteComponent.Output
import com.yet1other.bit.feature.groups.invite.InviteComponent.Person
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: "Camp B" with two of four people; a tap on a person selects them. */
class PreviewInviteComponent(isNew: Boolean = true, private val onOutput: (Output) -> Unit = {}) : InviteComponent {

    private val state = MutableValue(
        InviteComponent.Model(
            name = if (isNew) InviteComponent.Name("Camp B", left = null) else null,
            query = "",
            people = listOf(
                person("Sam", 0x7C41, reachable = true, selected = true),
                person("Alex", 0xB71C, reachable = true, selected = true, verified = true),
                person("Nino", 0x3F2A),
                person("Dato", 0x56B0, obstacle = GroupCandidate.Obstacle.NeedsUpdate),
            ),
            nobody = false,
            selected = 2,
            max = 49,
            canFinish = true,
        ),
    )
    override val model: Value<InviteComponent.Model> = state
    override val notices: Flow<Notice> = emptyFlow()

    override fun onNameChanged(text: String) {
        state.value = state.value.copy(name = InviteComponent.Name(text, left = null), canFinish = text.isNotBlank())
    }

    override fun onQueryChanged(query: String) {
        state.value = state.value.copy(query = query)
    }

    override fun onPersonClicked(id: PeerId) {
        val people = state.value.people.map { if (it.id == id) it.copy(selected = !it.selected) else it }
        state.value = state.value.copy(people = people, selected = people.count { it.selected })
    }

    override fun onDoneClicked() = Unit

    override fun onCloseClicked() = onOutput(Output.Closed)

    private fun person(
        nickname: String,
        code: Long,
        reachable: Boolean = false,
        selected: Boolean = false,
        verified: Boolean = false,
        obstacle: GroupCandidate.Obstacle? = null,
    ): Person {
        val id = PeerId(code shl 48)
        return Person(id, PeerName(nickname, id.code), Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex), verified, reachable, selected, obstacle, enabled = obstacle == null)
    }
}
