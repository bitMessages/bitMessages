package com.yet1other.bit.feature.groups.leave

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Model
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

internal class DefaultLeaveGroupComponent(
    componentContext: ComponentContext,
    private val groups: GroupRepository,
    private val group: ChatId,
    private val onOutput: (Output) -> Unit,
) : LeaveGroupComponent, ComponentContext by componentContext {

    private val state = MutableValue(Model(name = null))
    override val model: Value<Model> = state

    private val scope = coroutineScope()

    /** Being stored: a second tap adds nothing, and Cancel could not take it back. */
    private var leaving = false

    init {
        scope.launch {
            groups.group(group).collect {
                if (it != null) {
                    state.value =
                        state.value.copy(
                            name = it.summary.name,
                            yours = it.yours,
                            creator = it.members.firstOrNull { member -> member.creator && !member.you }?.peer?.name,
                            removed = it.summary.membership == GroupMembership.Removed,
                        )
                } else {
                    // Gone without this question: without a name nothing is drawn, and nobody could cancel it.
                    onCancelClicked()
                }
            }
        }
    }

    override fun onLeaveClicked() {
        if (leaving) return
        leaving = true
        scope.launch {
            storing(
                onNotStored = {
                    leaving = false
                    state.value = state.value.copy(notSaved = true)
                },
            ) {
                groups.leave(group)
                onOutput(Output.Left)
            }
        }
    }

    override fun onCancelClicked() {
        if (!leaving) onOutput(Output.Cancelled)
    }
}

@Inject
internal class DefaultLeaveGroupComponentFactory(private val groups: GroupRepository) : LeaveGroupComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        group: ChatId,
        onOutput: (Output) -> Unit,
    ): LeaveGroupComponent = DefaultLeaveGroupComponent(componentContext, groups, group, onOutput)
}
