package com.yet1other.bit.feature.onboarding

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
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Sheet
import com.yet1other.bit.feature.onboarding.mapper.toModel
import com.yet1other.bit.feature.onboarding.store.OnboardingStore
import com.yet1other.bit.feature.onboarding.store.OnboardingStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class DefaultOnboardingComponent(
    componentContext: ComponentContext,
    storeFactory: OnboardingStoreFactory,
    private val avatarPicker: AvatarPickerComponent.Factory,
) : OnboardingComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create() }
    private val sheetNavigation = SlotNavigation<SheetConfig>()

    override val model: Value<OnboardingComponent.Model> = store.asValue().map { it.toModel() }

    override val notSaved: Flow<Unit> =
        store.labels.map { label ->
            when (label) {
                OnboardingStore.Label.NotSaved -> Unit
            }
        }

    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(
            source = sheetNavigation,
            // Not saved: after process death the store starts again from the first step, where no picker opens.
            serializer = null,
            key = "sheet",
            handleBackButton = true,
            childFactory = ::sheet,
        )

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.AvatarPicker ->
                Sheet.AvatarPicker(avatarPicker(context, config.start, ::onAvatarPickerOutput))
        }

    private fun onAvatarPickerOutput(output: AvatarPickerComponent.Output) {
        if (output is AvatarPickerComponent.Output.Chosen)
            store.accept(OnboardingStore.Intent.ChooseAvatar(output.avatar))
        sheetNavigation.dismiss()
    }

    override fun onPrimaryClicked() = store.accept(OnboardingStore.Intent.Primary)

    override fun onSecondaryClicked() = store.accept(OnboardingStore.Intent.Secondary)

    override fun onBackClicked() = store.accept(OnboardingStore.Intent.Back)

    override fun onNicknameChanged(text: String) = store.accept(OnboardingStore.Intent.ChangeNickname(text))

    override fun onAvatarClicked() {
        val state = store.state
        val default = state.keys?.defaultAvatar ?: return
        val start = AvatarPickerComponent.Start(state.nickname, state.avatar ?: default, default)
        sheetNavigation.activate(SheetConfig.AvatarPicker(start))
    }

    private sealed interface SheetConfig {
        data class AvatarPicker(val start: AvatarPickerComponent.Start) : SheetConfig
    }
}

@Inject
internal class DefaultOnboardingComponentFactory(
    private val storeFactory: OnboardingStoreFactory,
    private val avatarPicker: AvatarPickerComponent.Factory,
) : OnboardingComponent.Factory {
    override fun invoke(componentContext: ComponentContext): OnboardingComponent =
        DefaultOnboardingComponent(componentContext, storeFactory, avatarPicker)
}
