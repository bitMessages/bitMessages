package com.yet1other.bit.feature.tab.settings.page.privacy.verified

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent.Output
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.store.VerifiedPeersStoreFactory
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable

internal class DefaultVerifiedPeersComponent(
    componentContext: ComponentContext,
    storeFactory: VerifiedPeersStoreFactory,
    private val chats: ChatRepository,
    private val qrCode: QrCodeComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : VerifiedPeersComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val scope = coroutineScope()
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<VerifiedPeersComponent.Model> =
        store.asValue().map { it.toModel(TimeZone.currentSystemDefault()) }

    private val profileNotStored = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val notSaved: Flow<Unit> = profileNotStored

    override val pageSlot: Value<ChildSlot<*, QrCodeComponent>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = { config, context ->
                when (config) {
                    PageConfig.Scan -> qrCode(context, QrCodeComponent.Half.Scan, ::onQrCodeOutput)
                }
            },
        )

    private fun onQrCodeOutput(output: QrCodeComponent.Output) =
        when (output) {
            QrCodeComponent.Output.Back -> pageNavigation.dismiss()
            is QrCodeComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    /** A profile is opened by its chat. Only you have none, and you are not on the list. */
    override fun onPeerClicked(peer: PeerId) {
        scope.launch {
            storing(onNotStored = { profileNotStored.tryEmit(Unit) }) {
                chats.privateChat(peer)?.let { onOutput(Output.OpenProfile(it)) }
            }
        }
    }

    override fun onVerifySomebodyClicked() {
        onOutput(Output.OpeningQrCode)
        pageNavigation.activate(PageConfig.Scan)
    }

    override fun closeQrCode() = pageNavigation.dismiss()

    override fun onBackClicked() = onOutput(Output.Back)

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object Scan : PageConfig
    }
}

@Inject
internal class DefaultVerifiedPeersComponentFactory(
    private val storeFactory: VerifiedPeersStoreFactory,
    private val chats: ChatRepository,
    private val qrCode: QrCodeComponent.Factory,
) : VerifiedPeersComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): VerifiedPeersComponent =
        DefaultVerifiedPeersComponent(componentContext, storeFactory, chats, qrCode, onOutput)
}
