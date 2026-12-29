package com.yet1other.bit.feature.groups.info.rename

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.feature.groups.ByteLimit
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent.Model
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent.Output
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer

internal class DefaultRenameGroupComponent(
    componentContext: ComponentContext,
    private val groups: GroupRepository,
    private val group: ChatId,
    private val name: String,
    private val onOutput: (Output) -> Unit,
) : RenameGroupComponent, ComponentContext by componentContext {

    private val state = MutableValue(modelOf(stateKeeper.consume(KEY, String.serializer()) ?: name))
    override val model: Value<Model> = state

    private val scope = coroutineScope()

    /** Being stored: a second tap adds nothing, and Cancel could not take it back. */
    private var saving = false

    init {
        stateKeeper.register(KEY, String.serializer()) { state.value.name }
    }

    private fun modelOf(text: String) = Model(
        name = text,
        left = ByteLimit.charsLeft(text, GroupLimits.MAX_NAME_BYTES),
        canSave = GroupLimits.normalizeName(text).let { it != null && it != name },
    )

    override fun onNameChanged(text: String) {
        if (!saving) state.value = modelOf(ByteLimit.fit(text, GroupLimits.MAX_NAME_BYTES))
    }

    override fun onSaveClicked() {
        if (saving || !state.value.canSave) return
        saving = true
        scope.launch {
            when (groups.rename(group, state.value.name)) {
                GroupChangeResult.Done -> onOutput(Output.Closed)
                GroupChangeResult.Invalid, GroupChangeResult.NotAllowed -> onOutput(Output.NotPossible)
                GroupChangeResult.NotStored -> {
                    saving = false
                    state.value = state.value.copy(notSaved = true)
                }
            }
        }
    }

    override fun onCancelClicked() {
        if (!saving) onOutput(Output.Closed)
    }

    private companion object {
        const val KEY = "name"
    }
}

@Inject
internal class DefaultRenameGroupComponentFactory(private val groups: GroupRepository) : RenameGroupComponent.Factory {
    override fun invoke(componentContext: ComponentContext, group: ChatId, name: String, onOutput: (Output) -> Unit): RenameGroupComponent =
        DefaultRenameGroupComponent(componentContext, groups, group, name, onOutput)
}
