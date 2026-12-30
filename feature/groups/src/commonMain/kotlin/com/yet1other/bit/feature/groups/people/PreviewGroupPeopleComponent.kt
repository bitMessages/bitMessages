package com.yet1other.bit.feature.groups.people

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Chosen
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Notice
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Output
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent.Person
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.SeenTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: five people, the first [chosen] of them taken; a tap takes somebody or lets them
 * go.
 */
class PreviewGroupPeopleComponent(
    isNew: Boolean = true,
    chosen: Int = 0,
    max: Int = 49,
    nobody: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : GroupPeopleComponent {

    private val everybody =
        if (nobody) emptyList()
        else
            listOf(
                person("Mariam", 0x4821, verified = true),
                person("Sam", 0x7C41, verified = true),
                person("Levan", 0x1290, verified = true, reach = PersonReach.Seen(SeenTime.Today("13:05"))),
                person("Nino", 0x5512),
                person("Giorgi", 0x6634, needsUpdate = true),
            )

    private val state =
        MutableValue(
            GroupPeopleComponent.Model(
                    isNew,
                    query = "",
                    verified = emptyList(),
                    inArea = emptyList(),
                    chosen = emptyList(),
                    max,
                    nobody,
                    canFinish = false,
                )
                .choosing(everybody.take(chosen).map { it.id }),
        )
    override val model: Value<GroupPeopleComponent.Model> = state
    override val notices: Flow<Notice> = emptyFlow()

    private fun GroupPeopleComponent.Model.choosing(ids: List<PeerId>): GroupPeopleComponent.Model {
        val people = everybody.map {
            it.copy(chosen = it.id in ids, enabled = !it.needsUpdate && (it.id in ids || ids.size < max))
        }
        return copy(
            verified = people.filter { it.verified },
            inArea = people.filterNot { it.verified },
            chosen = ids.map { id -> people.first { it.id == id }.let { Chosen(id, it.name, it.avatar) } },
            canFinish = ids.isNotEmpty(),
        )
    }

    override fun onQueryChanged(query: String) {
        state.value = state.value.copy(query = query)
    }

    override fun onPersonClicked(id: PeerId) {
        val ids = state.value.chosen.map { it.id }
        state.value = state.value.choosing(if (id in ids) ids - id else ids + id)
    }

    override fun onDoneClicked() = onOutput(Output.Next)

    override fun onCloseClicked() = onOutput(Output.Closed)

    private fun person(
        nickname: String,
        code: Long,
        verified: Boolean = false,
        reach: PersonReach = PersonReach.Nearby,
        needsUpdate: Boolean = false,
    ): Person {
        val id = PeerId(code shl 48)
        val avatar = Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex)
        return Person(
            id,
            PeerName(nickname, id.code),
            avatar,
            verified,
            reach,
            chosen = false,
            needsUpdate,
            enabled = !needsUpdate,
        )
    }
}
