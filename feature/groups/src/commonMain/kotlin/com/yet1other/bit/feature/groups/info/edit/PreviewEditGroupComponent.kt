package com.yet1other.bit.feature.groups.info.edit

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Hint
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Model
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Output
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Step

/** For Compose previews and UI tests: the form, and the picker one step further. */
class PreviewEditGroupComponent(
    model: Model = Model("Camp B", Avatar.Shape(index = 24, color = 3)),
    private val onOutput: (Output) -> Unit = {},
) : EditGroupComponent {

    private val state = MutableValue(model)
    override val model: Value<Model> = state
    private val steps = MutableValue(FORM)
    override val stack: Value<ChildStack<*, Step>> = steps
    override val backHandler: BackDispatcher = BackDispatcher()

    override fun onNameChanged(text: String) {
        state.value = state.value.copy(name = text, hint = Hint.Usual)
    }

    override fun onAvatarClicked() {
        val picker =
            PreviewAvatarPickerComponent(
                state.value.avatar,
                nickname = state.value.name,
                owner = AvatarPickerComponent.Owner.Group,
            ) {
                onBackClicked()
            }
        steps.value = ChildStack(active = Child.Created("avatar", Step.Avatar(picker)), backStack = listOf(FORM.active))
    }

    override fun onSaveClicked() = onOutput(Output.Changed)

    override fun onBackClicked() {
        if (steps.value.backStack.isEmpty()) onCloseClicked() else steps.value = FORM
    }

    override fun onCloseClicked() = onOutput(Output.Closed)

    private companion object {
        val FORM: ChildStack<String, Step> = ChildStack(active = Child.Created("form", Step.Form))
    }
}
