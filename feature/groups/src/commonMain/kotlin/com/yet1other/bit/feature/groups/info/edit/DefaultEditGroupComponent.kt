package com.yet1other.bit.feature.groups.info.edit

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.AvatarSerializer
import com.yet1other.bit.feature.groups.ByteLimit
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Hint
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Model
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Output
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Start
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Step
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal class DefaultEditGroupComponent(
    componentContext: ComponentContext,
    private val groups: GroupRepository,
    private val avatarPicker: AvatarPickerComponent.Factory,
    private val group: ChatId,
    private val start: Start,
    private val onOutput: (Output) -> Unit,
) : EditGroupComponent, ComponentContext by componentContext {

    private val state =
        MutableValue(
            (stateKeeper.consume(KEY, Saved.serializer()) ?: Saved(start.name, start.avatar)).let {
                Model(it.name, it.avatar)
            },
        )
    override val model: Value<Model> = state

    private val navigation = StackNavigation<Config>()

    override val stack: Value<ChildStack<*, Step>> =
        childStack(
            source = navigation,
            serializer = Config.serializer(),
            initialConfiguration = if (start.avatarOnly) Config.Avatar else Config.Form,
            key = "steps",
            handleBackButton = true,
            childFactory = ::step,
        )

    private val scope = coroutineScope()

    /** What the group has by now: a name can be stored and its avatar not. */
    private var stored = Saved(start.name, start.avatar)

    /** Being stored: a second tap adds nothing. */
    private var saving = false

    /** The sheet went down meanwhile. */
    private var closed = false

    init {
        stateKeeper.register(KEY, Saved.serializer()) { Saved(state.value.name, state.value.avatar) }
    }

    private fun step(config: Config, context: ComponentContext): Step =
        when (config) {
            Config.Form -> Step.Form
            Config.Avatar -> {
                val now = state.value
                val picker =
                    AvatarPickerComponent.Start(
                        now.name.trim(),
                        now.avatar,
                        start.default,
                        AvatarPickerComponent.Owner.Group,
                    )
                Step.Avatar(avatarPicker(context, picker, ::onAvatarOutput))
            }
        }

    private fun onAvatarOutput(output: AvatarPickerComponent.Output) {
        // The picker that has just left is still drawn, and a screen reader can press it: that would close or store the
        // form.
        if (stack.value.active.configuration != Config.Avatar) return
        if (output !is AvatarPickerComponent.Output.Chosen) return onBackClicked()
        state.value = state.value.copy(avatar = output.avatar, notSaved = false)
        if (stack.value.backStack.isEmpty()) onSaveClicked() else navigation.pop()
    }

    override fun onNameChanged(text: String) {
        if (saving) return
        val name = ByteLimit.fit(text, GroupLimits.MAX_NAME_BYTES)
        state.value =
            state.value.copy(name = name, hint = if (name != text) Hint.Longest else Hint.Usual, notSaved = false)
    }

    override fun onAvatarClicked() {
        if (!saving) navigation.pushNew(Config.Avatar)
    }

    override fun onSaveClicked() {
        if (saving) return
        val name = GroupLimits.normalizeName(state.value.name)
        if (name == null) {
            state.value = state.value.copy(hint = Hint.Missing)
            return
        }
        val avatar = state.value.avatar
        val renamed = name != stored.name
        val redrawn = avatar != stored.avatar
        if (!renamed && !redrawn)
            return onOutput(if (stored == Saved(start.name, start.avatar)) Output.Closed else Output.Changed)
        saving = true
        scope.launch {
            var result = if (renamed) groups.rename(group, name) else GroupChangeResult.Done
            if (result == GroupChangeResult.Done) {
                stored = stored.copy(name = name)
                // Without a choice of its own it stays the one made from the id.
                if (redrawn) result = groups.setAvatar(group, avatar.takeIf { it != start.default })
                if (result == GroupChangeResult.Done) stored = stored.copy(avatar = avatar)
            }
            when (result) {
                GroupChangeResult.Done ->
                    onOutput(if (stored.name == start.name) Output.AvatarChanged else Output.Changed)
                GroupChangeResult.Invalid,
                GroupChangeResult.NotAllowed -> onOutput(Output.NotPossible)
                GroupChangeResult.NotStored -> onNotStored()
            }
        }
    }

    /** The form says so, with the choice still in it. */
    private fun onNotStored() {
        saving = false
        if (closed) return onOutput(Output.NotSaved)
        state.value = state.value.copy(notSaved = true)
        if (stack.value.active.configuration != Config.Form) navigation.replaceAll(Config.Form)
    }

    override fun onBackClicked() {
        if (stack.value.backStack.isEmpty()) onCloseClicked() else navigation.pop()
    }

    override fun onCloseClicked() {
        if (saving) closed = true else onOutput(Output.Closed)
    }

    @Serializable
    private data class Saved(val name: String, @Serializable(with = AvatarSerializer::class) val avatar: Avatar)

    @Serializable
    private sealed interface Config {
        @Serializable data object Form : Config

        @Serializable data object Avatar : Config
    }

    private companion object {
        const val KEY = "edit"
    }
}

@Inject
internal class DefaultEditGroupComponentFactory(
    private val groups: GroupRepository,
    private val avatarPicker: AvatarPickerComponent.Factory,
) : EditGroupComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        group: ChatId,
        start: Start,
        onOutput: (Output) -> Unit,
    ): EditGroupComponent = DefaultEditGroupComponent(componentContext, groups, avatarPicker, group, start, onOutput)
}
