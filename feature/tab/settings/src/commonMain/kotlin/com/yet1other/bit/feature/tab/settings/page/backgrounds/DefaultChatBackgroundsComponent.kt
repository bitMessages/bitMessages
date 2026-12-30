package com.yet1other.bit.feature.tab.settings.page.backgrounds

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
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.feature.tab.settings.page.backgrounds.ChatBackgroundsComponent.Output
import com.yet1other.bit.feature.tab.settings.page.backgrounds.preview.BackgroundPreviewComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.store.ChatBackgroundsStore
import com.yet1other.bit.feature.tab.settings.page.backgrounds.store.ChatBackgroundsStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The preview is a child of this gallery (AGENTS.md: the component that shows it owns the slot). */
internal class DefaultChatBackgroundsComponent(
    componentContext: ComponentContext,
    storeFactory: ChatBackgroundsStoreFactory,
    private val onOutput: (Output) -> Unit,
) : ChatBackgroundsComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val previewNavigation = SlotNavigation<PreviewConfig>()

    override val model: Value<ChatBackgroundsComponent.Model> =
        store.asValue().map { ChatBackgroundsComponent.Model(current = it.current) }

    override val notSaved: Flow<Unit> = store.labels.filterIsInstance<ChatBackgroundsStore.Label.NotSaved>().map {}

    override val previewSlot: Value<ChildSlot<*, BackgroundPreviewComponent>> =
        childSlot(
            source = previewNavigation,
            serializer = PreviewConfig.serializer(),
            key = "preview",
            handleBackButton = true,
            childFactory = { config, _ -> Preview(config.background) },
        )

    init {
        // The gallery stays when the background was not stored: "Not saved" shows here.
        coroutineScope().launch {
            store.labels.collect { if (it == ChatBackgroundsStore.Label.Stored) onOutput(Output.BackgroundSet) }
        }
    }

    override fun onBackgroundClicked(background: ChatBackground) = previewNavigation.activate(PreviewConfig(background))

    override fun onPreviewDismissed() = previewNavigation.dismiss()

    override fun onBackClicked() = onOutput(Output.Back)

    private inner class Preview(override val background: ChatBackground) : BackgroundPreviewComponent {
        override fun onSetClicked() {
            store.accept(ChatBackgroundsStore.Intent.Set(background))
            previewNavigation.dismiss()
        }

        override fun onCancelClicked() = previewNavigation.dismiss()
    }

    @Serializable private data class PreviewConfig(val background: ChatBackground)
}

@Inject
internal class DefaultChatBackgroundsComponentFactory(
    private val storeFactory: ChatBackgroundsStoreFactory,
) : ChatBackgroundsComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ChatBackgroundsComponent =
        DefaultChatBackgroundsComponent(componentContext, storeFactory, onOutput)
}
