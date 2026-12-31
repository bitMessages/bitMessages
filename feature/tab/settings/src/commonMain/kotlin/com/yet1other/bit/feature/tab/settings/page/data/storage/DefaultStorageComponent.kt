package com.yet1other.bit.feature.tab.settings.page.data.storage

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
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Output
import com.yet1other.bit.feature.tab.settings.page.data.storage.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.data.storage.mapper.toNotice
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

internal class DefaultStorageComponent(
    componentContext: ComponentContext,
    storeFactory: StorageStoreFactory,
    private val onOutput: (Output) -> Unit,
) : StorageComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val dialogNavigation = SlotNavigation<DialogConfig>()

    override val model: Value<StorageComponent.Model> = store.asValue().map { it.toModel() }

    override val notices: Flow<Notice> =
        store.labels.map { label ->
            when (label) {
                is StorageStore.Label.Cleared -> label.content.toNotice()
            }
        }

    override val dialogSlot: Value<ChildSlot<*, Dialog>> =
        childSlot(
            source = dialogNavigation,
            serializer = DialogConfig.serializer(),
            key = "dialog",
            handleBackButton = true,
            childFactory = { config, _ ->
                when (config) {
                    is DialogConfig.Clear -> Dialog.Clear(config.bytes, config.kinds)
                }
            },
        )

    override fun onKindClicked(kind: StoredKind) = store.accept(StorageStore.Intent.Tick(kind))

    override fun onClearClicked() {
        val going = store.state.toClear
        if (going.isEmpty() || store.state.clearing) return
        dialogNavigation.activate(DialogConfig.Clear(going.values.sum(), going.keys))
    }

    /** What the question named, whatever is ticked since. */
    override fun onClearConfirmed() {
        when (val dialog = dialogSlot.value.child?.instance) {
            is Dialog.Clear -> {
                dialogNavigation.dismiss()
                store.accept(StorageStore.Intent.Clear(dialog.kinds))
            }
            null -> Unit
        }
    }

    override fun onDialogDismissed() = dialogNavigation.dismiss()

    override fun onChatClicked(chat: ChatId) = onOutput(Output.OpenChat(chat))

    override fun onBackClicked() = onOutput(Output.Back)

    @Serializable
    private sealed interface DialogConfig {
        @Serializable data class Clear(val bytes: Long, val kinds: Set<StoredKind>) : DialogConfig
    }
}

@Inject
internal class DefaultStorageComponentFactory(private val storeFactory: StorageStoreFactory) :
    StorageComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): StorageComponent =
        DefaultStorageComponent(componentContext, storeFactory, onOutput)
}
