package com.yet1other.bit.feature.tab.settings.page.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.settings.LiveHistory
import com.yet1other.bit.feature.tab.settings.dialog.choice.ChoiceComponent
import com.yet1other.bit.feature.tab.settings.dialog.choice.DefaultChoiceComponent
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent.Output
import com.yet1other.bit.feature.tab.settings.page.chats.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.chats.store.ChatsAndMediaStore
import com.yet1other.bit.feature.tab.settings.page.chats.store.ChatsAndMediaStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/**
 * The Live area history row and its choice dialog. The rows the Model leaves out are never clicked, so their intents
 * do nothing here. The dialog keeps its own selection until OK, which writes the setting.
 */
internal class DefaultChatsAndMediaComponent(
    componentContext: ComponentContext,
    storeFactory: ChatsAndMediaStoreFactory,
    private val onOutput: (Output) -> Unit,
) : ChatsAndMediaComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val dialogNavigation = SlotNavigation<DialogConfig>()

    override val model: Value<ChatsAndMediaComponent.Model> = store.asValue().map { it.toModel() }

    override val notSaved: Flow<Unit> = store.labels.map { label ->
        when (label) {
            ChatsAndMediaStore.Label.NotSaved -> Unit
        }
    }

    override val dialogSlot: Value<ChildSlot<*, Dialog>> = childSlot(
        source = dialogNavigation,
        serializer = DialogConfig.serializer(),
        key = "dialog",
        handleBackButton = true,
        childFactory = ::dialog,
    )

    private fun dialog(config: DialogConfig, context: ComponentContext): Dialog =
        when (config) {
            is DialogConfig.LiveHistoryChoice -> Dialog.LiveHistoryChoice(
                DefaultChoiceComponent(context, LiveHistory.entries, config.selected) { output ->
                    if (output is ChoiceComponent.Output.Confirmed) {
                        store.accept(ChatsAndMediaStore.Intent.SelectLiveHistory(output.value))
                    }
                    dialogNavigation.dismiss()
                },
            )
        }

    override fun onGroupHistoryClicked() = Unit

    override fun onLiveHistoryClicked() =
        dialogNavigation.activate(DialogConfig.LiveHistoryChoice(store.state.liveHistory))

    override fun onOutboxPeriodClicked() = Unit

    override fun onAutoDownloadClicked() = Unit

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onDialogDismissed() = dialogNavigation.dismiss()

    @Serializable
    private sealed interface DialogConfig {
        /** Starts on [selected], the stored choice when the row was tapped. */
        @Serializable
        data class LiveHistoryChoice(val selected: LiveHistory) : DialogConfig
    }
}

@Inject
internal class DefaultChatsAndMediaComponentFactory(
    private val storeFactory: ChatsAndMediaStoreFactory,
) : ChatsAndMediaComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatsAndMediaComponent =
        DefaultChatsAndMediaComponent(componentContext, storeFactory, onOutput)
}
