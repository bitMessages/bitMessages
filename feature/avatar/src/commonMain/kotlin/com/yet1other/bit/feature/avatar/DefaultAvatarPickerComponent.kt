package com.yet1other.bit.feature.avatar

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Output
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Start
import com.yet1other.bit.feature.avatar.mapper.toModel
import com.yet1other.bit.feature.avatar.store.AvatarPickerStore
import com.yet1other.bit.feature.avatar.store.AvatarPickerStoreFactory
import dev.zacsweers.metro.Inject

internal class DefaultAvatarPickerComponent(
    componentContext: ComponentContext,
    storeFactory: AvatarPickerStoreFactory,
    start: Start,
    private val onOutput: (Output) -> Unit,
) : AvatarPickerComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(start) }

    override val model: Value<AvatarPickerComponent.Model> = store.asValue().map { it.toModel() }

    override fun onKindClicked(kind: Kind) = store.accept(AvatarPickerStore.Intent.ChooseKind(kind))

    override fun onColorClicked(color: Int) = store.accept(AvatarPickerStore.Intent.ChooseColor(color))

    override fun onPictureClicked(index: Int) = store.accept(AvatarPickerStore.Intent.ChoosePicture(index))

    override fun onShuffleClicked() = store.accept(AvatarPickerStore.Intent.Shuffle)

    override fun onUseDefaultClicked() = store.accept(AvatarPickerStore.Intent.UseDefault)

    override fun onSaveClicked() = onOutput(Output.Chosen(store.state.avatar))

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultAvatarPickerComponentFactory(
    private val storeFactory: AvatarPickerStoreFactory,
) : AvatarPickerComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        start: Start,
        onOutput: (Output) -> Unit,
    ): AvatarPickerComponent = DefaultAvatarPickerComponent(componentContext, storeFactory, start, onOutput)
}
