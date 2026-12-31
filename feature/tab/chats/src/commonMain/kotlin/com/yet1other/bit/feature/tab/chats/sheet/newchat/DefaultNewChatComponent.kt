package com.yet1other.bit.feature.tab.chats.sheet.newchat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.AvatarSerializer
import com.yet1other.bit.feature.avatar.RandomAvatar
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Step
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import dev.zacsweers.metro.Inject
import kotlinx.serialization.Serializable

internal class DefaultNewChatComponent(
    componentContext: ComponentContext,
    private val message: NewMessageComponent.Factory,
    private val people: GroupPeopleComponent.Factory,
    private val name: GroupNameComponent.Factory,
    private val avatarPicker: AvatarPickerComponent.Factory,
    private val scan: ScanCodeComponent.Factory,
    randomAvatar: RandomAvatar,
    private val bluetooth: Value<ChatsComponent.Bluetooth>,
    private val onOutput: (Output) -> Unit,
) : NewChatComponent, ComponentContext by componentContext {

    /** The group so far. The steps come and go, so it is kept here. */
    private var draft =
        stateKeeper.consume(KEY, Draft.serializer()) ?: randomAvatar().let { Draft(avatar = it, firstAvatar = it) }

    init {
        stateKeeper.register(KEY, Draft.serializer()) { draft }
    }

    private val navigation = StackNavigation<Config>()

    override val stack: Value<ChildStack<*, Step>> =
        childStack(
            source = navigation,
            serializer = Config.serializer(),
            initialConfiguration = Config.Message,
            key = "steps",
            handleBackButton = true,
            childFactory = ::step,
        )

    private fun step(config: Config, context: ComponentContext): Step =
        when (config) {
            Config.Message -> Step.Message(message(context, bluetooth, ::onMessageOutput))
            Config.People -> Step.People(people(context, null, draft.people, ::onPeopleOutput))
            Config.Name -> Step.Name(name(context, draft.people, draft.name, draft.avatar, ::onNameOutput))
            Config.Avatar ->
                Step.Avatar(
                    avatarPicker(
                        context,
                        AvatarPickerComponent.Start(
                            draft.name.trim(),
                            draft.avatar,
                            draft.firstAvatar,
                            AvatarPickerComponent.Owner.NewGroup,
                        ),
                        ::onAvatarOutput,
                    ),
                )
            Config.Scan -> Step.Scan(scan(context, ScanCodeComponent.AfterVerified.OpenChat, ::onScanOutput))
        }

    /** A step that has just left is still drawn, and a screen reader can press it: that must not go another step. */
    private inline fun from(step: Config, go: () -> Unit) {
        if (stack.value.active.configuration == step) go()
    }

    private fun onMessageOutput(output: NewMessageComponent.Output) =
        when (output) {
            NewMessageComponent.Output.Close -> onOutput(Output.Close)
            NewMessageComponent.Output.NewGroup -> from(Config.Message) { navigation.pushNew(Config.People) }
            NewMessageComponent.Output.ScanCode -> from(Config.Message) { navigation.pushNew(Config.Scan) }
            NewMessageComponent.Output.FixBluetooth -> onOutput(Output.FixBluetooth)
            is NewMessageComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    private fun onPeopleOutput(output: GroupPeopleComponent.Output) =
        when (output) {
            GroupPeopleComponent.Output.Closed -> from(Config.People) { navigation.pop() }
            is GroupPeopleComponent.Output.ChosenChanged -> draft = draft.copy(people = output.people)
            GroupPeopleComponent.Output.Next -> from(Config.People) { navigation.pushNew(Config.Name) }
            is GroupPeopleComponent.Output.Invited,
            is GroupPeopleComponent.Output.NotInvited -> Unit // Only of a group that is there.
        }

    private fun onNameOutput(output: GroupNameComponent.Output) =
        when (output) {
            GroupNameComponent.Output.Back -> from(Config.Name) { navigation.pop() }
            GroupNameComponent.Output.Closed -> onOutput(Output.Close)
            GroupNameComponent.Output.NotMade -> onOutput(Output.NotSaved)
            is GroupNameComponent.Output.NameChanged -> draft = draft.copy(name = output.name)
            GroupNameComponent.Output.ChooseAvatar -> from(Config.Name) { navigation.pushNew(Config.Avatar) }
            is GroupNameComponent.Output.Created -> onOutput(Output.OpenChat(output.chat))
        }

    private fun onAvatarOutput(output: AvatarPickerComponent.Output) =
        from(Config.Avatar) {
            if (output is AvatarPickerComponent.Output.Chosen) {
                draft = draft.copy(avatar = output.avatar)
                stack.value.backStack.forEach { (it.instance as? Step.Name)?.component?.onAvatarChosen(output.avatar) }
            }
            navigation.pop()
        }

    private fun onScanOutput(output: ScanCodeComponent.Output) =
        when (output) {
            ScanCodeComponent.Output.Back -> from(Config.Scan) { navigation.pop() }
            is ScanCodeComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    override fun onBackClicked() {
        val step = stack.value.active.instance
        when {
            step is Step.Name -> step.component.onBackClicked()
            stack.value.backStack.isEmpty() -> onOutput(Output.Close)
            else -> navigation.pop()
        }
    }

    override fun onCloseClicked() {
        val step = stack.value.active.instance
        if (step is Step.Name) step.component.onCloseClicked() else onOutput(Output.Close)
    }

    /** [firstAvatar]: what "Use default" goes back to. */
    @Serializable
    private data class Draft(
        val people: Set<PeerId> = emptySet(),
        val name: String = "",
        @Serializable(with = AvatarSerializer::class) val avatar: Avatar,
        @Serializable(with = AvatarSerializer::class) val firstAvatar: Avatar,
    )

    @Serializable
    private sealed interface Config {
        @Serializable data object Message : Config

        @Serializable data object People : Config

        @Serializable data object Name : Config

        @Serializable data object Avatar : Config

        @Serializable data object Scan : Config
    }

    private companion object {
        const val KEY = "group"
    }
}

@Inject
internal class DefaultNewChatComponentFactory(
    private val message: NewMessageComponent.Factory,
    private val people: GroupPeopleComponent.Factory,
    private val name: GroupNameComponent.Factory,
    private val avatarPicker: AvatarPickerComponent.Factory,
    private val scan: ScanCodeComponent.Factory,
    private val randomAvatar: RandomAvatar,
) : NewChatComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        bluetooth: Value<ChatsComponent.Bluetooth>,
        onOutput: (Output) -> Unit,
    ): NewChatComponent =
        DefaultNewChatComponent(
            componentContext,
            message,
            people,
            name,
            avatarPicker,
            scan,
            randomAvatar,
            bluetooth,
            onOutput,
        )
}
