package com.yet1other.bit.feature.tab.chats

import kotlinx.coroutines.launch
import com.yet1other.bit.common.decompose.coroutineScope
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.FabAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Output
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Page
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Sheet
import com.yet1other.bit.feature.tab.chats.mapper.toModel
import com.yet1other.bit.feature.tab.chats.mapper.toNetworkSheetModel
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.store.ChatsStore
import com.yet1other.bit.feature.tab.chats.store.ChatsStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlin.time.Clock

/**
 * Private chats, search, the network chip and its sheet, the Bluetooth card, the Live area row (M3), and pin, mute and
 * archive by swipe, custom action or selection. The Model leaves out what the domain cannot do yet (Delete,
 * [ChatsComponent.Model.fab], snackbars), so the intents for them are never called from the UI and do nothing here.
 */
internal class DefaultChatsComponent(
    componentContext: ComponentContext,
    storeFactory: ChatsStoreFactory,
    private val networkSheet: NetworkSheetComponent.Factory,
    private val archive: ArchiveComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : ChatsComponent, ComponentContext by componentContext {

    // Retained across configuration changes (instanceKeeper) and disposed with the component.
    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val zone = TimeZone.currentSystemDefault()
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<ChatsComponent.Model> = store.asValue().map { it.toModel(zone, Clock.System.now()) }

    /** Back ends selection mode before it leaves the tab. */
    private val selectionBack = BackCallback(isEnabled = false) { store.accept(ChatsStore.Intent.ClearSelection) }

    init {
        backHandler.register(selectionBack)
        val watch = store.asValue().subscribe { selectionBack.isEnabled = it.selection.isNotEmpty() }
        lifecycle.doOnDestroy(watch::cancel)
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    is ChatsStore.Label.OpenChat -> onOutput(Output.OpenChat(label.id))
                }
            }
        }
    }

    override val sheetSlot: Value<ChildSlot<*, Sheet>> = childSlot(
        source = sheetNavigation,
        serializer = SheetConfig.serializer(),
        key = "sheet",
        handleBackButton = true,
        childFactory = ::sheet,
    )

    /** The Archived page over the list; back closes it. */
    override val pageSlot: Value<ChildSlot<*, Page>> = childSlot(
        source = pageNavigation,
        serializer = PageConfig.serializer(),
        key = "page",
        handleBackButton = true,
        childFactory = ::page,
    )

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            SheetConfig.Network -> Sheet.Network(
                networkSheet(context, store.asValue().map { it.toNetworkSheetModel() }) { output ->
                    when (output) {
                        // Settings > Network comes with M3; the Model keeps its button hidden until then.
                        NetworkSheetComponent.Output.Close, NetworkSheetComponent.Output.OpenNetworkSettings ->
                            sheetNavigation.dismiss()
                    }
                },
            )
        }

    private fun page(config: PageConfig, context: ComponentContext): Page =
        when (config) {
            PageConfig.Archive -> Page.Archive(
                archive(context) { output ->
                    when (output) {
                        ArchiveComponent.Output.Back -> pageNavigation.dismiss()
                        // The page stays under the chat, so back from the chat returns to it.
                        is ArchiveComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
                    }
                },
            )
        }

    override fun onSearchChanged(query: String) = store.accept(ChatsStore.Intent.Search(query))

    override fun onChatClicked(id: ChatId) {
        if (selecting()) store.accept(ChatsStore.Intent.ToggleSelected(id)) else onOutput(Output.OpenChat(id))
    }

    override fun onChatLongClicked(id: ChatId) {
        if (!selecting()) store.accept(ChatsStore.Intent.ToggleSelected(id))
    }

    override fun onChatAction(id: ChatId, action: ChatAction) = store.accept(ChatsStore.Intent.Act(id, action))

    override fun onSelectionAction(action: ChatAction) = store.accept(ChatsStore.Intent.ActOnSelection(action))

    override fun onSelectionCancelled() = store.accept(ChatsStore.Intent.ClearSelection)

    private fun selecting(): Boolean = store.state.selection.isNotEmpty()

    override fun onSectionClicked(kind: SectionKind) = store.accept(ChatsStore.Intent.ToggleSection(kind))

    override fun onNetworkClicked() = sheetNavigation.activate(SheetConfig.Network)

    override fun onBluetoothActionClicked() = store.accept(ChatsStore.Intent.FixBluetooth)

    override fun onLiveAreaClicked() = store.accept(ChatsStore.Intent.OpenLiveArea)

    override fun onArchivedClicked() = pageNavigation.activate(PageConfig.Archive)

    override fun onFabActionClicked(action: FabAction) = Unit

    override fun onSnackbarActionClicked() = Unit

    override fun onSnackbarDismissed() = Unit

    override fun onSheetDismissed() = sheetNavigation.dismiss()

    @Serializable
    private sealed interface SheetConfig {
        @Serializable
        data object Network : SheetConfig
    }

    @Serializable
    private sealed interface PageConfig {
        @Serializable
        data object Archive : PageConfig
    }
}

@Inject
internal class ChatsComponentFactory(
    private val storeFactory: ChatsStoreFactory,
    private val networkSheet: NetworkSheetComponent.Factory,
    private val archive: ArchiveComponent.Factory,
) : ChatsComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatsComponent =
        DefaultChatsComponent(componentContext, storeFactory, networkSheet, archive, onOutput)
}
