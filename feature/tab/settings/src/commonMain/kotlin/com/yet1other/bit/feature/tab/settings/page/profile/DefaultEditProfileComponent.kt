package com.yet1other.bit.feature.tab.settings.page.profile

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
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.FullPage
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Output
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Sheet
import com.yet1other.bit.feature.tab.settings.page.profile.mapper.toModel
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStore.Intent
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStoreFactory
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal class DefaultEditProfileComponent(
    componentContext: ComponentContext,
    storeFactory: EditProfileStoreFactory,
    private val avatarPicker: AvatarPickerComponent.Factory,
    private val qrCode: QrCodeComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : EditProfileComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore {
        storeFactory.create(stateKeeper.consume(KEY, EditProfileStore.Draft.serializer()))
    }
    private val dialogNavigation = SlotNavigation<DialogConfig>()
    private val sheetNavigation = SlotNavigation<SheetConfig>()
    private val pageNavigation = SlotNavigation<PageConfig>()

    override val model: Value<EditProfileComponent.Model> = store.asValue().map { it.toModel() }

    /** Only with changes: without them Back and the gesture belong to the page itself. */
    private val changesBack = BackCallback(isEnabled = false) { onBackClicked() }

    init {
        stateKeeper.register(KEY, EditProfileStore.Draft.serializer()) {
            store.state.let { EditProfileStore.Draft(it.name, it.avatar) }
        }
        // Registered before the slots: Back goes to the newest one first.
        backHandler.register(changesBack)
        lifecycle.doOnDestroy(store.asValue().subscribe { changesBack.isEnabled = it.changed }::cancel)
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    EditProfileStore.Label.Saved -> onOutput(Output.Closed)
                }
            }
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
                    DialogConfig.DiscardChanges -> Dialog.DiscardChanges
                }
            },
        )

    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(
            source = sheetNavigation,
            serializer = SheetConfig.serializer(),
            key = "sheet",
            handleBackButton = true,
            childFactory = { config, context ->
                when (config) {
                    is SheetConfig.AvatarPicker ->
                        Sheet.AvatarPicker(avatarPicker(context, config.start, ::onAvatarPickerOutput))
                }
            },
        )

    override val pageSlot: Value<ChildSlot<*, FullPage>> =
        childSlot(
            source = pageNavigation,
            serializer = PageConfig.serializer(),
            key = "page",
            handleBackButton = true,
            childFactory = { config, context ->
                when (config) {
                    PageConfig.QrCode -> FullPage.QrCode(qrCode(context, QrCodeComponent.Half.MyCode, ::onQrCodeOutput))
                }
            },
        )

    private fun onAvatarPickerOutput(output: AvatarPickerComponent.Output) {
        if (output is AvatarPickerComponent.Output.Chosen) store.accept(Intent.ChangeAvatar(output.avatar))
        sheetNavigation.dismiss()
    }

    private fun onQrCodeOutput(output: QrCodeComponent.Output) =
        when (output) {
            QrCodeComponent.Output.Back -> pageNavigation.dismiss()
            is QrCodeComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    override fun onNameChanged(text: String) = store.accept(Intent.ChangeName(text))

    override fun onAvatarClicked() {
        val now = store.state
        val avatar = now.shownAvatar ?: return
        val identity = now.identity ?: return
        sheetNavigation.activate(
            SheetConfig.AvatarPicker(AvatarPickerComponent.Start(now.shownName, avatar, identity.keys.defaultAvatar)),
        )
    }

    override fun onSaveClicked() = store.accept(Intent.Save)

    override fun onMyQrCodeClicked() {
        onOutput(Output.OpeningQrCode)
        pageNavigation.activate(PageConfig.QrCode)
    }

    override fun closeQrCode() = pageNavigation.dismiss()

    override fun onBackClicked() {
        val now = store.state
        when {
            // It closes by itself in a moment, or says that it did not work.
            now.saving -> Unit
            now.changed -> dialogNavigation.activate(DialogConfig.DiscardChanges)
            else -> onOutput(Output.Closed)
        }
    }

    override fun onDiscardClicked() = onOutput(Output.Closed)

    override fun onDialogDismissed() = dialogNavigation.dismiss()

    @Serializable
    private sealed interface DialogConfig {
        @Serializable data object DiscardChanges : DialogConfig
    }

    @Serializable
    private sealed interface SheetConfig {
        @Serializable data class AvatarPicker(val start: AvatarPickerComponent.Start) : SheetConfig
    }

    @Serializable
    private sealed interface PageConfig {
        @Serializable data object QrCode : PageConfig
    }

    private companion object {
        const val KEY = "profile"
    }
}

@Inject
internal class DefaultEditProfileComponentFactory(
    private val storeFactory: EditProfileStoreFactory,
    private val avatarPicker: AvatarPickerComponent.Factory,
    private val qrCode: QrCodeComponent.Factory,
) : EditProfileComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): EditProfileComponent =
        DefaultEditProfileComponent(componentContext, storeFactory, avatarPicker, qrCode, onOutput)
}
