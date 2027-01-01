package com.yet1other.bit.feature.root.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallRepository
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallRepository
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.call.group.GroupCallComponent
import com.yet1other.bit.feature.call.live.main.LiveCallComponent
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.store.RootStore
import com.yet1other.bit.feature.root.main.store.RootStoreFactory
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal class DefaultRootComponent(
    componentContext: ComponentContext,
    startLink: AppLink?,
    private val factories: RootFactories,
    private val calls: CallRepository,
    private val groupCalls: GroupCallRepository,
    private val live: LiveCallRepository,
    storeFactory: RootStoreFactory,
) : RootComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val navigation = StackNavigation<Config>()

    override val stack: Value<ChildStack<*, RootComponent.Child>> =
        childStack(
            source = navigation,
            serializer = Config.serializer(),
            initialConfiguration = Config.Waiting(blocked = false, startChatId = startLink?.chat?.value),
            childFactory = ::child,
        )

    override val theme: Value<ThemeMode> = store.asValue().map { it.theme }

    override val appearance: Value<Appearance> = store.asValue().map { it.appearance }

    private val wipeNavigation = SlotNavigation<WipeConfig>()

    override val wipeSlot: Value<ChildSlot<*, WipeComponent>> =
        childSlot(
            source = wipeNavigation,
            serializer = WipeConfig.serializer(),
            key = "wipe",
            // A wipe failed in this process and the activity was made again: C11's error frame, to hold again
            // (architecture §3.7).
            initialConfiguration = { if (store.state.wipe is WipeState.Failed) WipeConfig else null },
            handleBackButton = false,
        ) { _, context ->
            factories.wipe(context, ::onWipeOutput)
        }

    private val callNavigation = SlotNavigation<CallConfig>()

    override val callSlot: Value<ChildSlot<*, RootComponent.CallChild>> =
        childSlot(
            source = callNavigation,
            // No call lives longer than the process.
            serializer = null,
            key = "call",
            // The call has Back of its own: it makes the page small and never ends the call.
            handleBackButton = false,
        ) { config, context ->
            when (config) {
                is CallConfig.Private ->
                    RootComponent.CallChild.Private(factories.call(context, config.id, ::onCallOutput))
                is CallConfig.Group ->
                    RootComponent.CallChild.Group(factories.groupCall(context, config.id, ::onGroupCallOutput))
                is CallConfig.Live ->
                    RootComponent.CallChild.Live(factories.liveCall(context, config.id, ::onLiveCallOutput))
            }
        }

    private val tabs: TabComponent?
        get() = (stack.value.active.instance as? RootComponent.Child.Tab)?.component

    private fun onCallOutput(output: CallComponent.Output) {
        when (output) {
            is CallComponent.Output.OpenChat ->
                if (output.withRecorder) tabs?.openRecorder(output.id) else tabs?.openChat(output.id)
        }
    }

    private fun onGroupCallOutput(output: GroupCallComponent.Output) {
        when (output) {
            is GroupCallComponent.Output.OpenChat -> tabs?.openChat(output.id)
        }
    }

    private fun onLiveCallOutput(output: LiveCallComponent.Output) {
        when (output) {
            is LiveCallComponent.Output.OpenChat -> tabs?.openChat(output.id)
        }
    }

    /** One component for each call, for as long as there is one. */
    private suspend fun followCalls() {
        combine(calls.call, groupCalls.call, live.call) { call, group, live ->
                val all = listOfNotNull(call?.toShown(), group?.toShown(), live?.toShown())
                val shown = all.firstOrNull { !it.isOver } ?: all.firstOrNull()
                // What the others still say after their end makes room for it.
                all.forEach { if (it != shown && it.isOver) dismiss(it.config) }
                shown?.config
            }
            .distinctUntilChanged()
            .collect { if (it == null) callNavigation.dismiss() else callNavigation.activate(it) }
    }

    private fun Call.toShown() = ShownCall(CallConfig.Private(id), isOver = stage is CallStage.Over)

    private fun GroupCall.toShown() = ShownCall(CallConfig.Group(id), isOver = stage is GroupCallStage.Over)

    private fun LiveCall.toShown() = ShownCall(CallConfig.Live(id), isOver = end != null)

    private fun dismiss(call: CallConfig) =
        when (call) {
            is CallConfig.Private -> calls.dismiss(call.id)
            is CallConfig.Group -> groupCalls.dismiss(call.id)
            is CallConfig.Live -> live.dismiss(call.id)
        }

    override fun openWipe() {
        if (wipeSlot.value.child == null) wipeNavigation.activate(WipeConfig)
    }

    private fun onWipeOutput(output: WipeComponent.Output) {
        when (output) {
            WipeComponent.Output.Close -> wipeNavigation.dismiss()
            // C11 stays: the screens under it are over a sealed database. Android restarts the process; on Apple
            // platforms the launch puts what comes next in the place of this root.
            WipeComponent.Output.Wiped -> Unit
        }
    }

    override fun onBackClicked() = navigation.pop()

    override fun openLink(link: AppLink) {
        if (store.state.wipe != WipeState.Idle) return
        when (val top = top()) {
            // The tabs are not made yet: they start on the newest chat asked for.
            is Config.Waiting -> {
                navigation.replaceAll(top.copy(startChatId = link.chat.value))
                store.accept(RootStore.Intent.CheckStartChat(link.chat))
            }
            is Config.Tab -> store.accept(RootStore.Intent.OpenChat(link.chat))
            Config.Onboarding -> Unit // Without an identity there is no chat.
        }
    }

    private val AppLink.chat: ChatId
        get() =
            when (this) {
                is AppLink.Chat -> id
            }

    private fun top(): Config = stack.value.active.configuration as Config

    private fun waitingChatId(): Long? = (top() as? Config.Waiting)?.startChatId

    init {
        val scope = coroutineScope()
        scope.launch { followCalls() }
        scope.launch {
            store.labels.collect { label ->
                when (label) {
                    is RootStore.Label.OpenChat -> tabs?.openChat(label.id, label.invited)
                }
            }
        }
        // From the start link, or from the saved state.
        waitingChatId()?.let { store.accept(RootStore.Intent.CheckStartChat(ChatId(it))) }
        val watch = store.asValue().subscribe(::follow)
        lifecycle.doOnDestroy(watch::cancel)
    }

    /**
     * Onboarding until Ready; restored tabs stay as they are. The stack always holds one destination. The countdown of
     * the title of Chats has no wipe screen of its own: from its zero on, C11 shows the steps and a failed one with its
     * second try (ADR-039, amendment of 2026-12-22). The hold has C11 open already.
     */
    private fun follow(state: RootStore.State) {
        if (state.wipe is WipeState.Erasing || state.wipe is WipeState.Failed) openWipe()
        val top = top()
        val next =
            when (state.identity) {
                IdentityState.Loading -> top
                IdentityState.NeedsOnboarding -> Config.Onboarding
                is IdentityState.Ready -> if (top is Config.Tab) top else firstTabs(state.startChat) ?: top
                IdentityState.Locked -> Config.Waiting(blocked = true, startChatId = waitingChatId())
                IdentityState.Failed -> Config.Waiting(blocked = true, startChatId = waitingChatId(), failed = true)
            }
        if (next != top) navigation.replaceAll(next)
    }

    /** The tabs on the chat that waits, if it can be opened; null while the store still reads it. */
    private fun firstTabs(checked: RootStore.StartChat?): Config.Tab? {
        val asked = waitingChatId() ?: return Config.Tab()
        if (checked == null || checked.id.value != asked) return null
        return Config.Tab(asked.takeIf { checked.canOpen }, checked.invited)
    }

    private fun child(config: Config, context: ComponentContext): RootComponent.Child =
        when (config) {
            is Config.Waiting -> RootComponent.Child.Waiting(config.blocked, config.failed)
            Config.Onboarding -> RootComponent.Child.Onboarding(factories.onboarding(context))
            is Config.Tab ->
                RootComponent.Child.Tab(
                    factories.tab(
                        context,
                        config.startChatId?.let { TabComponent.StartChat(ChatId(it), config.invited) },
                        ::onTabOutput,
                    ),
                )
        }

    private fun onTabOutput(output: TabComponent.Output) {
        when (output) {
            TabComponent.Output.EmergencyWipe -> openWipe()
        }
    }

    @Serializable private data object WipeConfig

    private sealed interface CallConfig {
        data class Private(val id: Long) : CallConfig

        data class Group(val id: Long) : CallConfig

        data class Live(val id: Long) : CallConfig
    }

    private data class ShownCall(val config: CallConfig, val isOver: Boolean)

    /**
     * The chat the app was asked for goes from [Waiting] to [Tab] when the identity is ready. It waits here and not in
     * the store, because the stack saves it (ADR-057). A state saved before 2026-12-23 has none.
     */
    @Serializable
    private sealed interface Config {
        @Serializable
        data class Waiting(val blocked: Boolean, val startChatId: Long? = null, val failed: Boolean = false) : Config

        @Serializable data object Onboarding : Config

        @Serializable data class Tab(val startChatId: Long? = null, val invited: Boolean = false) : Config
    }
}

/** The children's factories (Metro wires each). */
@Inject
internal class RootFactories(
    val onboarding: OnboardingComponent.Factory,
    val tab: TabComponent.Factory,
    val wipe: WipeComponent.Factory,
    val call: CallComponent.Factory,
    val groupCall: GroupCallComponent.Factory,
    val liveCall: LiveCallComponent.Factory,
)

@Inject
internal class DefaultRootComponentFactory(
    private val factories: RootFactories,
    private val calls: CallRepository,
    private val groupCalls: GroupCallRepository,
    private val live: LiveCallRepository,
    private val storeFactory: RootStoreFactory,
) : RootComponent.Factory {
    override fun invoke(componentContext: ComponentContext, startLink: AppLink?): RootComponent =
        DefaultRootComponent(componentContext, startLink, factories, calls, groupCalls, live, storeFactory)
}
