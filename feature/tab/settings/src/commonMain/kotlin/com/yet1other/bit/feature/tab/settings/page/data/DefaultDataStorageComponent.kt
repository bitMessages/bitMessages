package com.yet1other.bit.feature.tab.settings.page.data

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.feature.tab.settings.dialog.choice.ChoiceComponent
import com.yet1other.bit.feature.tab.settings.dialog.choice.DefaultChoiceComponent
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Output
import com.yet1other.bit.feature.tab.settings.page.data.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.Intent
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** A dialog keeps its own selection until OK, which writes the setting. */
internal class DefaultDataStorageComponent(
    componentContext: ComponentContext,
    storeFactory: DataStorageStoreFactory,
    private val storage: StorageComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : DataStorageComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val dialogNavigation = SlotNavigation<DialogConfig>()
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<DataStorageComponent.Model> = store.asValue().map { it.toModel() }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                DataStorageStore.Label.NotSaved -> Unit
            }
        }

    override val dialogSlot: Value<ChildSlot<*, Dialog>> =
        childSlot(
            source = dialogNavigation,
            serializer = DialogConfig.serializer(),
            key = "dialog",
            handleBackButton = true,
            childFactory = ::dialog,
        )

    override val pageSlot: Value<ChildSlot<*, StorageComponent>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = { config, context ->
                when (config) {
                    PageConfig.Storage -> storage(context, ::onStorageOutput)
                }
            },
        )

    init {
        // When this page opens, and when Storage closes over it: something may have been cleared there.
        lifecycle.doOnDestroy(pageSlot.subscribe { if (it.child == null) store.accept(Intent.ReadUsage) }::cancel)
    }

    private fun onStorageOutput(output: StorageComponent.Output) =
        when (output) {
            StorageComponent.Output.Back -> pageNavigation.dismiss()
            is StorageComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.chat))
        }

    private fun dialog(config: DialogConfig, context: ComponentContext): Dialog =
        when (config) {
            is DialogConfig.FileDownloadsChoice ->
                Dialog.FileDownloadsChoice(
                    choice(context, FileDownloads.entries, config.selected, Intent::SelectFileDownloads),
                )
            is DialogConfig.KeepingChoice ->
                Dialog.KeepingChoice(choice(context, MediaKeeping.entries, config.selected, Intent::SelectKeeping))
            is DialogConfig.LiveHistoryChoice ->
                Dialog.LiveHistoryChoice(
                    choice(context, LiveHistory.entries, config.selected, Intent::SelectLiveHistory),
                )
        }

    private fun <T : Any> choice(
        context: ComponentContext,
        options: List<T>,
        selected: T,
        intent: (T) -> Intent,
    ): ChoiceComponent<T> =
        DefaultChoiceComponent(context, options, selected) { output ->
            if (output is ChoiceComponent.Output.Confirmed) store.accept(intent(output.value))
            dialogNavigation.dismiss()
        }

    override fun onStorageClicked() = pageNavigation.activate(PageConfig.Storage)

    override fun onFileDownloadsClicked() =
        dialogNavigation.activate(DialogConfig.FileDownloadsChoice(store.state.fileDownloads))

    override fun onKeepingClicked() = dialogNavigation.activate(DialogConfig.KeepingChoice(store.state.keeping))

    override fun onLiveHistoryClicked() =
        dialogNavigation.activate(DialogConfig.LiveHistoryChoice(store.state.liveHistory))

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onDialogDismissed() = dialogNavigation.dismiss()

    /** Each starts on [selected][LiveHistoryChoice.selected], the stored choice when the row was tapped. */
    @Serializable
    private sealed interface DialogConfig {
        @Serializable data class FileDownloadsChoice(val selected: FileDownloads) : DialogConfig

        @Serializable data class KeepingChoice(val selected: MediaKeeping) : DialogConfig

        @Serializable data class LiveHistoryChoice(val selected: LiveHistory) : DialogConfig
    }

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object Storage : PageConfig
    }
}

@Inject
internal class DefaultDataStorageComponentFactory(
    private val storeFactory: DataStorageStoreFactory,
    private val storage: StorageComponent.Factory,
) : DataStorageComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): DataStorageComponent =
        DefaultDataStorageComponent(componentContext, storeFactory, storage, onOutput)
}
