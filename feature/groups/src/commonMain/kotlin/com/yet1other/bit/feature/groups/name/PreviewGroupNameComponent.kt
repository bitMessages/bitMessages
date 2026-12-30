package com.yet1other.bit.feature.groups.name

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Hint
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Notice
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Output
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Person
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** For Compose previews and UI tests: "Camp B" for four people. */
class PreviewGroupNameComponent(
    name: String = "Camp B",
    hint: Hint = Hint.Usual,
    private val onOutput: (Output) -> Unit = {},
) : GroupNameComponent {

    private val state =
        MutableValue(
            GroupNameComponent.Model(
                name = name,
                avatar = Avatar.Shape(index = 24, color = 3),
                hint = hint,
                people =
                    listOf(
                        Person(PeerName("Mariam", "4821"), Avatar.Emoji(index = 5, color = 0)),
                        Person(PeerName("Sam", "7C41"), Avatar.Shape(index = 47, color = 13)),
                        Person(PeerName("Levan", "1290"), Avatar.Shape(index = 74, color = 10)),
                        Person(PeerName("Nino", "5512"), Avatar.Letter(color = 3)),
                    ),
                canCreate = true,
            ),
        )
    override val model: Value<GroupNameComponent.Model> = state
    override val notices: Flow<Notice> = emptyFlow()

    override fun onNameChanged(text: String) {
        state.value = state.value.copy(name = text, hint = Hint.Usual)
    }

    override fun onAvatarClicked() = onOutput(Output.ChooseAvatar)

    override fun onAvatarChosen(avatar: Avatar) {
        state.value = state.value.copy(avatar = avatar)
    }

    override fun onCreateClicked() {
        if (state.value.name.isBlank()) state.value = state.value.copy(hint = Hint.Missing)
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onCloseClicked() = onOutput(Output.Closed)
}
