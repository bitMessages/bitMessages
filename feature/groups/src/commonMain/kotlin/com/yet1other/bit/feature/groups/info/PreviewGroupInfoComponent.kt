package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Model
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Sheet
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.edit.PreviewEditGroupComponent
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent
import com.yet1other.bit.feature.groups.info.member.PreviewMemberSheetComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.SeenTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.DayOfWeek

/** For Compose previews and UI tests: "Camp B" in one [state] of the board. */
class PreviewGroupInfoComponent(state: State = State.Creator, private val onOutput: (Output) -> Unit = {}) :
    GroupInfoComponent {

    enum class State {
        Creator,
        Member,
        Invited,
        CreatorLeft,
        Full,
        NobodyNear,
        Alone,
    }

    private val mutableModel = MutableValue(modelOf(state))
    override val model: Value<Model> = mutableModel
    private val sheets = MutableValue(ChildSlot<Any, Sheet>())
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = sheets
    override val dialogSlot: Value<ChildSlot<*, Dialog>> = MutableValue(ChildSlot<Any, Dialog>())
    override val notices: Flow<Notice> = emptyFlow()

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onMuteClicked() {
        mutableModel.value = mutableModel.value.copy(muted = !mutableModel.value.muted)
    }

    override fun onSearchClicked() = onOutput(Output.Search)

    override fun onAddClicked() = show(Sheet.Add(PreviewGroupPeopleComponent(isNew = false) { close() }))

    override fun onEditClicked() = edit()

    override fun onAvatarClicked() = edit()

    override fun onLeaveClicked() = onOutput(Output.Leave)

    override fun onMemberClicked(id: PeerId) {
        val member = mutableModel.value.run { invited + inArea + outOfRange }.first { it.id == id }
        show(
            Sheet.Member(
                PreviewMemberSheetComponent(
                    MemberSheetComponent.Model(member, MemberSheetComponent.Item.entries.take(2)),
                ) {
                    close()
                },
            ),
        )
    }

    private fun edit() {
        val now = mutableModel.value
        if (now.yours)
            show(
                Sheet.Edit(
                    PreviewEditGroupComponent(EditGroupComponent.Model(now.name, checkNotNull(now.avatar))) { close() },
                ),
            )
    }

    private fun show(sheet: Sheet) {
        sheets.value = ChildSlot(Child.Created(configuration = sheet::class, instance = sheet))
    }

    private fun close() {
        sheets.value = ChildSlot()
    }

    companion object {
        val MARIAM = person("Mariam", 0x4821, verified = true)

        private fun modelOf(state: State): Model {
            val yours = state != State.Member && state != State.CreatorLeft
            val near =
                listOf(
                    MARIAM.copy(creator = state == State.Member),
                    person("Sam", 0x7C41, verified = true),
                    person("Ana", 0x7750, verified = true),
                    person("Nino", 0x5512),
                )
            val far =
                listOf(
                    person("Levan", 0x1290, seen(SeenTime.Today("13:05")), verified = true),
                    person("Giorgi", 0x6634, seen(SeenTime.ThisWeek(DayOfWeek.MONDAY)), verified = true),
                    person("Tamar", 0x9043, seen(null)),
                )
            val inArea =
                when (state) {
                    State.NobodyNear,
                    State.Alone -> emptyList()
                    State.CreatorLeft -> near.drop(1)
                    else -> near
                }
            val outOfRange =
                when (state) {
                    State.NobodyNear -> near.map { it.copy(state = seen(SeenTime.Today("14:10"))) } + far
                    State.Alone -> emptyList()
                    State.Full -> far + (1..42L).map { person("Guest $it", it).copy(state = seen(null)) }
                    else -> far
                }
            return Model(
                name = "Camp B",
                avatar = Avatar.Shape(index = 24, color = 3),
                members = 1 + inArea.size + outOfRange.size,
                muted = false,
                yours = yours,
                full = state == State.Full,
                creatorWhoLeft = MARIAM.name.takeIf { state == State.CreatorLeft },
                invited =
                    if (state != State.Invited) emptyList()
                    else
                        listOf(
                            person("Dato", 0x2208, Member.State.Invited(arrived = true)),
                            person("Eka", 0x3171, Member.State.Invited(arrived = false), verified = true),
                        ),
                you = person("Rusudan", 0x5930).copy(creator = yours),
                inArea = inArea,
                outOfRange = outOfRange,
            )
        }

        private fun seen(at: SeenTime?) = Member.State.Joined(PersonReach.Seen(at))

        private fun person(
            nickname: String,
            code: Long,
            state: Member.State = Member.State.Joined(PersonReach.Nearby),
            verified: Boolean = false,
        ): Member {
            val id = PeerId(code shl 48)
            val avatar = Avatar.Shape(index = (code % 50).toInt(), color = id.colorIndex)
            return Member(id, PeerName(nickname, id.code), avatar, verified, blocked = false, creator = false, state)
        }
    }
}
