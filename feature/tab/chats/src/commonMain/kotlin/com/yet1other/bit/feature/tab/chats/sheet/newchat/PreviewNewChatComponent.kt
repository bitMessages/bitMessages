package com.yet1other.bit.feature.tab.chats.sheet.newchat

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.name.PreviewGroupNameComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Step
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.PreviewNewMessageComponent
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent

/** For Compose previews and UI tests: the steps, one after the other, as the Default. */
class PreviewNewChatComponent(private val onOutput: (Output) -> Unit = {}) : NewChatComponent {

    private val steps =
        MutableValue(
            stackOf(listOf("message" to Step.Message(PreviewNewMessageComponent(onOutput = ::onMessageOutput)))),
        )
    override val stack: Value<ChildStack<*, Step>> = steps

    private fun stackOf(steps: List<Pair<String, Step>>): ChildStack<String, Step> {
        val children = steps.map { (name, step) -> Child.Created(name, step) }
        return ChildStack(active = children.last(), backStack = children.dropLast(1))
    }

    private fun push(name: String, step: Step) {
        steps.value = stackOf(steps.value.items.map { it.configuration to it.instance } + (name to step))
    }

    private fun onMessageOutput(output: NewMessageComponent.Output) =
        when (output) {
            NewMessageComponent.Output.NewGroup ->
                push("people", Step.People(PreviewGroupPeopleComponent(chosen = 3, onOutput = ::onPeopleOutput)))
            NewMessageComponent.Output.ScanCode ->
                push("scan", Step.Scan(PreviewScanCodeComponent(onOutput = { onBackClicked() })))
            is NewMessageComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
            else -> onOutput(Output.Close)
        }

    private fun onPeopleOutput(output: GroupPeopleComponent.Output) =
        if (output == GroupPeopleComponent.Output.Next)
            push("name", Step.Name(PreviewGroupNameComponent(onOutput = ::onNameOutput)))
        else onBackClicked()

    private fun onNameOutput(output: GroupNameComponent.Output) =
        when (output) {
            GroupNameComponent.Output.ChooseAvatar ->
                push(
                    "avatar",
                    Step.Avatar(
                        PreviewAvatarPickerComponent(
                            nickname = "Camp B",
                            owner = AvatarPickerComponent.Owner.NewGroup,
                        ) {
                            onBackClicked()
                        },
                    ),
                )
            else -> onBackClicked()
        }

    override fun onBackClicked() {
        val items = steps.value.items
        if (items.size == 1) onOutput(Output.Close)
        else steps.value = stackOf(items.dropLast(1).map { it.configuration to it.instance })
    }

    override fun onCloseClicked() = onOutput(Output.Close)
}
