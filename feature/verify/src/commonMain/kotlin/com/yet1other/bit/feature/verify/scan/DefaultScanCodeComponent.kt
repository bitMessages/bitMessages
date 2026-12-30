package com.yet1other.bit.feature.verify.scan

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.AfterVerified
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Output
import com.yet1other.bit.feature.verify.scan.mapper.toModel
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

internal class DefaultScanCodeComponent(
    componentContext: ComponentContext,
    storeFactory: ScanCodeStoreFactory,
    after: AfterVerified,
    private val onOutput: (Output) -> Unit,
) : ScanCodeComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(after) }

    override val model: Value<ScanCodeComponent.Model> = store.asValue().map { it.toModel() }

    private val notSavedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val notSaved: Flow<Unit> = notSavedEvents

    init {
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    is ScanCodeStore.Label.OpenChat -> onOutput(Output.OpenChat(label.id))
                    ScanCodeStore.Label.NotSaved -> notSavedEvents.tryEmit(Unit)
                }
            }
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onCodeScanned(text: String) = store.accept(ScanCodeStore.Intent.CodeScanned(text))

    override fun onCameraChanged(camera: Camera) = store.accept(ScanCodeStore.Intent.CameraChanged(camera))

    override fun onTryAgainClicked() = store.accept(ScanCodeStore.Intent.TryAgain)

    override fun onMessageClicked() = store.accept(ScanCodeStore.Intent.Message)
}

@Inject
internal class DefaultScanCodeComponentFactory(private val storeFactory: ScanCodeStoreFactory) :
    ScanCodeComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        after: AfterVerified,
        onOutput: (Output) -> Unit,
    ): ScanCodeComponent = DefaultScanCodeComponent(componentContext, storeFactory, after, onOutput)
}
