package com.yet1other.bit.feature.groups.info.remove

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent.Model
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

internal class DefaultRemoveMemberComponent(
    componentContext: ComponentContext,
    private val groups: GroupRepository,
    private val group: ChatId,
    private val member: PeerId,
    nickname: String?,
    invited: Boolean,
    private val onOutput: (Output) -> Unit,
) : RemoveMemberComponent, ComponentContext by componentContext {

    private val state = MutableValue(Model(PeerName(nickname, member.code), invited))
    override val model: Value<Model> = state

    private val scope = coroutineScope()

    /** Being stored: a second tap adds nothing, and Cancel could not take it back. */
    private var removing = false

    override fun onRemoveClicked() {
        if (removing) return
        removing = true
        scope.launch {
            when (groups.remove(group, member)) {
                // Invalid: they are not in it any more, which is what was asked for.
                GroupChangeResult.Done, GroupChangeResult.Invalid -> onOutput(Output.Closed)
                GroupChangeResult.NotAllowed -> onOutput(Output.NotPossible)
                GroupChangeResult.NotStored -> {
                    removing = false
                    state.value = state.value.copy(notSaved = true)
                }
            }
        }
    }

    override fun onCancelClicked() {
        if (!removing) onOutput(Output.Closed)
    }
}

@Inject
internal class DefaultRemoveMemberComponentFactory(private val groups: GroupRepository) : RemoveMemberComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        group: ChatId,
        member: PeerId,
        nickname: String?,
        invited: Boolean,
        onOutput: (Output) -> Unit,
    ): RemoveMemberComponent = DefaultRemoveMemberComponent(componentContext, groups, group, member, nickname, invited, onOutput)
}
