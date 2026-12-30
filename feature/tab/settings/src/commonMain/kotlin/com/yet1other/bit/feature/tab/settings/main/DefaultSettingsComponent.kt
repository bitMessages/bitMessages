package com.yet1other.bit.feature.tab.settings.main

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.combine
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.AppLanguage
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.FullPage
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Output
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Page
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Row
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Sheet
import com.yet1other.bit.feature.tab.settings.main.mapper.toModel
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStoreFactory
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal class DefaultSettingsComponent(
    componentContext: ComponentContext,
    storeFactory: SettingsStoreFactory,
    private val children: SettingsChildFactories,
    settings: SettingsRepository,
    private val language: AppLanguage,
    private val onOutput: (Output) -> Unit,
) : SettingsComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val pageNavigation = SlotNavigation<PageConfig>()
    private val choosesLanguage = MutableValue(language.isChoosable)

    override val model: Value<SettingsComponent.Model> =
        combine(store.asValue(), choosesLanguage) { state, chooses -> state.toModel(settings.about.version, chooses) }

    override val notSaved: Flow<Unit> = store.labels.filter { it == SettingsStore.Label.NotSaved }.map {}

    init {
        // Back from the settings of the system, too.
        lifecycle.doOnResume { choosesLanguage.value = language.isChoosable }
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    is SettingsStore.Label.OpenChat -> onOutput(Output.OpenChat(label.chat))
                    SettingsStore.Label.NotSaved -> Unit
                }
            }
        }
    }

    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(
            source = sheetNavigation,
            serializer = SheetConfig.serializer(),
            key = "sheet",
            handleBackButton = true,
            childFactory = ::sheet,
        )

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
            is PageConfig.QrCode -> FullPage.QrCode(children.qrCode(context, config.start, ::onQrCodeOutput))
            PageConfig.EditProfile -> FullPage.EditProfile(children.editProfile(context, ::onEditProfileOutput))
        }

    private fun onQrCodeOutput(output: QrCodeComponent.Output) =
        when (output) {
            QrCodeComponent.Output.Back -> pageNavigation.dismiss()
            // The page stays under the chat: back in Settings the next friend can be scanned.
            is QrCodeComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    private fun onEditProfileOutput(output: EditProfileComponent.Output) =
        when (output) {
            EditProfileComponent.Output.Closed -> pageNavigation.dismiss()
            is EditProfileComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
            EditProfileComponent.Output.OpeningQrCode -> onOutput(Output.Opening(OwnPage.QrCode))
        }

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.AvatarPicker ->
                Sheet.AvatarPicker(children.avatarPicker(context, config.start, ::onAvatarPickerOutput))
        }

    private fun onAvatarPickerOutput(output: AvatarPickerComponent.Output) {
        if (output is AvatarPickerComponent.Output.Chosen) store.accept(SettingsStore.Intent.SetAvatar(output.avatar))
        sheetNavigation.dismiss()
    }

    override fun onMyQrCodeClicked() = open(OwnPage.QrCode, PageConfig.QrCode(QrCodeComponent.Half.MyCode))

    override fun onScanClicked() = open(OwnPage.QrCode, PageConfig.QrCode(QrCodeComponent.Half.Scan))

    override fun onEditProfileClicked() = open(OwnPage.EditProfile, PageConfig.EditProfile)

    /** The other pane hears it first, so there are never two. */
    private fun open(page: OwnPage, config: PageConfig) {
        onOutput(Output.Opening(page))
        pageNavigation.activate(config)
    }

    override fun close(page: OwnPage) =
        when (val open = pageSlot.value.child?.instance) {
            is FullPage.QrCode -> if (page == OwnPage.QrCode) pageNavigation.dismiss() else Unit
            is FullPage.EditProfile ->
                when (page) {
                    OwnPage.QrCode -> open.component.closeQrCode()
                    OwnPage.EditProfile -> pageNavigation.dismiss()
                }
            null -> Unit
        }

    override fun onAvatarClicked() {
        val identity = store.state.identity ?: return
        val start = AvatarPickerComponent.Start(identity.nickname, identity.avatar, identity.keys.defaultAvatar)
        sheetNavigation.activate(SheetConfig.AvatarPicker(start))
    }

    override fun onRowClicked(row: Row) =
        when (row) {
            Row.Saved -> store.accept(SettingsStore.Intent.OpenSaved)
            is Row.Archived -> onOutput(Output.OpenArchived)
            is Row.Notifications -> onOutput(Output.OpenPage(Page.Notifications))
            is Row.Privacy -> onOutput(Output.OpenPage(Page.Privacy))
            Row.DataStorage -> onOutput(Output.OpenPage(Page.DataStorage))
            is Row.Appearance -> onOutput(Output.OpenPage(Page.Appearance))
            is Row.Network -> onOutput(Output.OpenPage(Page.Network))
            Row.Language -> language.open()
            is Row.About -> onOutput(Output.OpenPage(Page.About))
            Row.EmergencyWipe -> onOutput(Output.EmergencyWipe)
        }

    @Serializable
    private sealed interface PageConfig {
        @Serializable data class QrCode(val start: QrCodeComponent.Half) : PageConfig

        @Serializable data object EditProfile : PageConfig
    }

    @Serializable
    private sealed interface SheetConfig {
        @Serializable data class AvatarPicker(val start: AvatarPickerComponent.Start) : SheetConfig
    }
}

/** The factories of the children, so the component factory takes one dependency for them. */
@Inject
internal class SettingsChildFactories(
    val qrCode: QrCodeComponent.Factory,
    val editProfile: EditProfileComponent.Factory,
    val avatarPicker: AvatarPickerComponent.Factory,
)

@Inject
internal class DefaultSettingsComponentFactory(
    private val storeFactory: SettingsStoreFactory,
    private val children: SettingsChildFactories,
    private val settings: SettingsRepository,
    private val language: AppLanguage,
) : SettingsComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): SettingsComponent =
        DefaultSettingsComponent(componentContext, storeFactory, children, settings, language, onOutput)
}
