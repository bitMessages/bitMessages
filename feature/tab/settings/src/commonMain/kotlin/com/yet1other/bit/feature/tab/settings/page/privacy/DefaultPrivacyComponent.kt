package com.yet1other.bit.feature.tab.settings.page.privacy

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.settings.page.privacy.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStore
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The switches. The Blocked row and the Verified peers are not shown (M5), so their intents do nothing. */
internal class DefaultPrivacyComponent(
    componentContext: ComponentContext,
    storeFactory: PrivacyStoreFactory,
    private val onOutput: (PrivacyComponent.Output) -> Unit,
) : PrivacyComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<PrivacyComponent.Model> = store.asValue().map { it.toModel() }

    override val notSaved: Flow<Unit> = store.labels.map { label ->
        when (label) {
            PrivacyStore.Label.NotSaved -> Unit
        }
    }

    override val dialogSlot: Value<ChildSlot<*, PrivacyComponent.Dialog>> =
        MutableValue(ChildSlot<Nothing, PrivacyComponent.Dialog>())

    override fun onReadReceiptsToggled() = store.accept(PrivacyStore.Intent.ToggleReadReceipts)

    override fun onTypingIndicatorToggled() = store.accept(PrivacyStore.Intent.ToggleTypingIndicator)

    override fun onEraseSavedToggled() = store.accept(PrivacyStore.Intent.ToggleEraseSaved)

    override fun onBlockedClicked() = Unit

    override fun onVerifiedPeerClicked(chat: ChatId) = Unit

    override fun onBackClicked() = onOutput(PrivacyComponent.Output.Back)

    override fun onDialogDismissed() = Unit
}

@Inject
internal class DefaultPrivacyComponentFactory(
    private val storeFactory: PrivacyStoreFactory,
) : PrivacyComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (PrivacyComponent.Output) -> Unit,
    ): PrivacyComponent = DefaultPrivacyComponent(componentContext, storeFactory, onOutput)
}
