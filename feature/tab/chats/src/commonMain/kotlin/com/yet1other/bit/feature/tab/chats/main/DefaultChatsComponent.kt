package com.yet1other.bit.feature.tab.chats.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnStop
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Output
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Page
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Sheet
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.WipeCountdown
import com.yet1other.bit.feature.tab.chats.main.mapper.toModel
import com.yet1other.bit.feature.tab.chats.main.mapper.toNetworkSheetModel
import com.yet1other.bit.feature.tab.chats.main.store.ChatsStore
import com.yet1other.bit.feature.tab.chats.main.store.ChatsStoreFactory
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable

/**
 * Private chats, groups, search, the network chip and its sheet, the Bluetooth card, the Live area row (M3), and pin,
 * mute and archive by swipe, custom action or selection. The Model leaves out what the domain cannot do yet (Delete,
 * snackbars), so the intents for them are never called from the UI and do nothing here.
 */
internal class DefaultChatsComponent(
    componentContext: ComponentContext,
    storeFactory: ChatsStoreFactory,
    private val networkSheet: NetworkSheetComponent.Factory,
    private val newChat: NewChatComponent.Factory,
    private val archive: ArchiveComponent.Factory,
    private val wipe: WipeService,
    private val saved: SavedMessagesRepository,
    private val onOutput: (Output) -> Unit,
) : ChatsComponent, ComponentContext by componentContext {

    // Retained across configuration changes (instanceKeeper) and disposed with the component.
    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone
        get() = TimeZone.currentSystemDefault()

    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<ChatsComponent.Model> = store.asValue().map { it.toModel(zone, Clock.System.now()) }

    /** What a sheet that is closed by now could not store. */
    private val sheetNotSaved =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val notSaved: Flow<Unit> =
        merge(store.labels.filterIsInstance<ChatsStore.Label.NotSaved>().map {}, sheetNotSaved)

    /** Back ends selection mode before it leaves the tab. */
    private val selectionBack = BackCallback(isEnabled = false) { store.accept(ChatsStore.Intent.ClearSelection) }

    private val mutableWipeCountdown = MutableValue<WipeCountdown>(WipeCountdown.Hidden)
    override val wipeCountdown: Value<WipeCountdown> = mutableWipeCountdown

    /** Back stops the countdown before anything else it could do: the first thing a frightened user reaches for. */
    private val wipeBack = BackCallback(isEnabled = false, priority = BackCallback.PRIORITY_MAX) { stopWipe() }

    init {
        backHandler.register(selectionBack)
        backHandler.register(wipeBack)
        val watch = store.asValue().subscribe { selectionBack.isEnabled = it.selection.isNotEmpty() }
        lifecycle.doOnDestroy(watch::cancel)
        val scope = coroutineScope()
        scope.launch {
            store.labels.collect { label ->
                when (label) {
                    is ChatsStore.Label.OpenChat -> onOutput(Output.OpenChat(label.id))
                    ChatsStore.Label.NotSaved -> Unit // Goes out as notSaved.
                }
            }
        }
        // As in the wipe itself, a choice that cannot be read counts as erase (ADR-052, rule 1).
        val eraseSaved = saved.eraseOnWipe.catch { emit(true) }.onStart { emit(true) }
        scope.launch {
            combine(wipe.state, eraseSaved, ::Pair).collect { (state, erase) -> onWipeState(state, !erase) }
        }
        // In the call itself, not in a collector: a collector may run only after the app is back (ADR-039). This is
        // the list leaving the screen for any reason: a dark screen, another app, another tab, a chat over the list.
        lifecycle.doOnStop { stopWipe(leftScreen = true) }
        // Still on screen but maybe covered: Control Center and system dialogs on iOS, a permission dialog on Android.
        // The shade on Android is no pause: see [onWindowFocusLost].
        lifecycle.doOnPause { stopWipe(leftScreen = true) }
        lifecycle.doOnDestroy { wipe.countdownCancelled() }
    }

    private fun onWipeState(state: WipeState, keepsSaved: Boolean) {
        if (state is WipeState.CountingDown) {
            showWipe(WipeCountdown.Running(state.secondsLeft, WipeService.COUNTDOWN_SECONDS, keepsSaved))
        } else if (mutableWipeCountdown.value is WipeCountdown.Running) {
            showWipe(WipeCountdown.Hidden)
        }
    }

    private fun showWipe(countdown: WipeCountdown) {
        wipeBack.isEnabled = countdown is WipeCountdown.Running
        mutableWipeCountdown.value = countdown
    }

    private fun stopWipe(leftScreen: Boolean = false) {
        if (wipe.state.value !is WipeState.CountingDown) return
        wipe.countdownCancelled()
        showWipe(WipeCountdown.Stopped(leftScreen))
    }

    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(
            source = sheetNavigation,
            serializer = SheetConfig.serializer(),
            key = "sheet",
            handleBackButton = true,
            childFactory = ::sheet,
        )

    /** The Archived page over the list; back closes it. */
    override val pageSlot: Value<ChildSlot<*, Page>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = ::page,
        )

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            SheetConfig.Network ->
                Sheet.Network(
                    networkSheet(context, store.asValue().map { it.toNetworkSheetModel() }) { output ->
                        when (output) {
                            // Settings > Network comes with M3; the Model keeps its button hidden until then.
                            NetworkSheetComponent.Output.Close,
                            NetworkSheetComponent.Output.OpenNetworkSettings -> sheetNavigation.dismiss()
                        }
                    },
                )
            SheetConfig.NewChat ->
                Sheet.NewChat(
                    newChat(context, model.map { it.network.bluetooth }) { output ->
                        when (output) {
                            NewChatComponent.Output.Close -> sheetNavigation.dismiss()
                            NewChatComponent.Output.NotSaved -> {
                                sheetNavigation.dismiss()
                                sheetNotSaved.tryEmit(Unit)
                            }
                            NewChatComponent.Output.FixBluetooth -> onBluetoothActionClicked()
                            is NewChatComponent.Output.OpenChat -> {
                                sheetNavigation.dismiss()
                                onOutput(Output.OpenChat(output.id))
                            }
                        }
                    },
                )
        }

    private fun page(config: PageConfig, context: ComponentContext): Page =
        when (config) {
            PageConfig.Archive ->
                Page.Archive(
                    archive(context) { output ->
                        when (output) {
                            ArchiveComponent.Output.Back -> pageNavigation.dismiss()
                            // The page stays under the chat, so back from the chat returns to it.
                            is ArchiveComponent.Output.OpenChat -> open(output.id)
                        }
                    },
                )
        }

    override fun onSearchChanged(query: String) = store.accept(ChatsStore.Intent.Search(query))

    override fun onChatClicked(id: ChatId) {
        if (selecting()) store.accept(ChatsStore.Intent.ToggleSelected(id)) else open(id)
    }

    private fun open(id: ChatId) {
        val chat = store.state.chats.firstOrNull { it.id == id }
        onOutput(Output.OpenChat(id, invited = chat?.group?.membership == GroupMembership.Invited))
    }

    override fun onChatLongClicked(id: ChatId) {
        if (!selecting()) store.accept(ChatsStore.Intent.ToggleSelected(id))
    }

    override fun onChatAction(id: ChatId, action: ChatAction) =
        if (action == ChatAction.Leave) onOutput(Output.LeaveGroup(id))
        else store.accept(ChatsStore.Intent.Act(id, action))

    override fun onSelectionAction(action: ChatAction) {
        if (action != ChatAction.Leave) return store.accept(ChatsStore.Intent.ActOnSelection(action))
        // One question for one group.
        val id = store.state.selection.singleOrNull() ?: return
        store.accept(ChatsStore.Intent.ClearSelection)
        onOutput(Output.LeaveGroup(id))
    }

    override fun onSelectionCancelled() = store.accept(ChatsStore.Intent.ClearSelection)

    private fun selecting(): Boolean = store.state.selection.isNotEmpty()

    override fun onNetworkClicked() {
        stopWipe(leftScreen = true) // The sheet covers the countdown, and one that nobody sees must not run.
        sheetNavigation.activate(SheetConfig.Network)
    }

    override fun onBluetoothActionClicked() = store.accept(ChatsStore.Intent.FixBluetooth)

    override fun onLiveAreaClicked() = store.accept(ChatsStore.Intent.OpenLiveArea)

    override fun onArchivedClicked() {
        stopWipe(leftScreen = true) // As under the network sheet.
        pageNavigation.activate(PageConfig.Archive)
    }

    override fun onCreateClicked() {
        stopWipe(leftScreen = true) // As under the network sheet.
        sheetNavigation.activate(SheetConfig.NewChat)
    }

    override fun onSnackbarActionClicked() = Unit

    override fun onSnackbarDismissed() = Unit

    override fun onInvitationNotSaved() {
        sheetNotSaved.tryEmit(Unit)
    }

    override fun onSheetDismissed() = sheetNavigation.dismiss()

    /**
     * The title is not there while rows are selected. A press that arrives after the app lost the front starts nothing:
     * its onPause has already gone by and would not stop it.
     */
    override fun onTitleLongPressed() {
        if (selecting() || lifecycle.state < Lifecycle.State.RESUMED) return
        wipe.countdownStarted()
    }

    override fun onWipeCancelled() = stopWipe()

    override fun onWindowFocusLost() = stopWipe(leftScreen = true)

    override fun onWipeNoticeDismissed() {
        if (mutableWipeCountdown.value is WipeCountdown.Stopped) showWipe(WipeCountdown.Hidden)
    }

    @Serializable
    private sealed interface SheetConfig {
        @Serializable data object Network : SheetConfig

        @Serializable data object NewChat : SheetConfig
    }

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object Archive : PageConfig
    }
}

@Inject
internal class ChatsComponentFactory(
    private val storeFactory: ChatsStoreFactory,
    private val networkSheet: NetworkSheetComponent.Factory,
    private val newChat: NewChatComponent.Factory,
    private val archive: ArchiveComponent.Factory,
    private val wipe: WipeService,
    private val saved: SavedMessagesRepository,
) : ChatsComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatsComponent =
        DefaultChatsComponent(componentContext, storeFactory, networkSheet, newChat, archive, wipe, saved, onOutput)
}
