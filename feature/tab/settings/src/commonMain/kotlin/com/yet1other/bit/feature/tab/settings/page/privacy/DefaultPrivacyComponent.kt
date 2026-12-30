package com.yet1other.bit.feature.tab.settings.page.privacy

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
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent.FullPage
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStore
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStoreFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

internal class DefaultPrivacyComponent(
    componentContext: ComponentContext,
    storeFactory: PrivacyStoreFactory,
    private val pages: PrivacyPageFactories,
    private val onOutput: (PrivacyComponent.Output) -> Unit,
) : PrivacyComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<PrivacyComponent.Model> = store.asValue().map { it.toModel() }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                PrivacyStore.Label.NotSaved -> Unit
            }
        }

    private val pageNavigation = SlotNavigation<PageConfig>()

    override val pageSlot: Value<ChildSlot<*, FullPage>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = ::page,
        )

    private fun page(config: PageConfig, context: ComponentContext): FullPage =
        when (config) {
            PageConfig.Blocked -> FullPage.Blocked(pages.blocked(context, ::onBlockedPeersOutput))
            PageConfig.Verified -> FullPage.Verified(pages.verified(context, ::onVerifiedPeersOutput))
            PageConfig.EditProfile -> FullPage.EditProfile(pages.editProfile(context, ::onEditProfileOutput))
        }

    private fun onBlockedPeersOutput(output: BlockedPeersComponent.Output) =
        when (output) {
            BlockedPeersComponent.Output.Back -> pageNavigation.dismiss()
        }

    private fun onVerifiedPeersOutput(output: VerifiedPeersComponent.Output) =
        when (output) {
            VerifiedPeersComponent.Output.Back -> pageNavigation.dismiss()
            is VerifiedPeersComponent.Output.OpenProfile -> onOutput(PrivacyComponent.Output.OpenProfile(output.chat))
            is VerifiedPeersComponent.Output.OpenChat -> onOutput(PrivacyComponent.Output.OpenChat(output.chat))
            VerifiedPeersComponent.Output.OpeningQrCode -> onOutput(PrivacyComponent.Output.Opening(OwnPage.QrCode))
        }

    private fun onEditProfileOutput(output: EditProfileComponent.Output) =
        when (output) {
            EditProfileComponent.Output.Closed -> pageNavigation.dismiss()
            is EditProfileComponent.Output.OpenChat -> onOutput(PrivacyComponent.Output.OpenChat(output.id))
            EditProfileComponent.Output.OpeningQrCode -> onOutput(PrivacyComponent.Output.Opening(OwnPage.QrCode))
        }

    override fun onReadReceiptsToggled() = store.accept(PrivacyStore.Intent.ToggleReadReceipts)

    override fun onTypingIndicatorToggled() = store.accept(PrivacyStore.Intent.ToggleTypingIndicator)

    override fun onEraseSavedToggled() = store.accept(PrivacyStore.Intent.ToggleEraseSaved)

    override fun onBlockedClicked() = pageNavigation.activate(PageConfig.Blocked)

    override fun onVerifiedClicked() = pageNavigation.activate(PageConfig.Verified)

    override fun onEditProfileClicked() {
        onOutput(PrivacyComponent.Output.Opening(OwnPage.EditProfile))
        pageNavigation.activate(PageConfig.EditProfile)
    }

    override fun close(page: OwnPage) =
        when (val open = pageSlot.value.child?.instance) {
            is FullPage.EditProfile ->
                when (page) {
                    OwnPage.QrCode -> open.component.closeQrCode()
                    OwnPage.EditProfile -> pageNavigation.dismiss()
                }
            is FullPage.Verified -> if (page == OwnPage.QrCode) open.component.closeQrCode() else Unit
            is FullPage.Blocked,
            null -> Unit
        }

    override fun onBackClicked() = onOutput(PrivacyComponent.Output.Back)

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object Blocked : PageConfig

        @Serializable data object Verified : PageConfig

        @Serializable data object EditProfile : PageConfig
    }
}

/** The pages this one opens over itself; one parameter for the constructor. */
@Inject
internal class PrivacyPageFactories(
    val blocked: BlockedPeersComponent.Factory,
    val verified: VerifiedPeersComponent.Factory,
    val editProfile: EditProfileComponent.Factory,
)

@Inject
internal class DefaultPrivacyComponentFactory(
    private val storeFactory: PrivacyStoreFactory,
    private val pages: PrivacyPageFactories,
) : PrivacyComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (PrivacyComponent.Output) -> Unit,
    ): PrivacyComponent = DefaultPrivacyComponent(componentContext, storeFactory, pages, onOutput)
}
