package com.yet1other.bit.feature.call.main

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.feature.call.main.CallComponent.Sheet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For Compose previews and UI tests. */
class PreviewCallComponent(model: Model) : CallComponent {

    override val model: Value<Model> = MutableValue(model)
    override val loudness: StateFlow<Float> = MutableStateFlow(0.5f)
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = MutableValue(ChildSlot<Unit, Sheet>())
    override val backHandler: BackHandler = BackDispatcher()

    override fun onMinimizeClicked() = Unit

    override fun onOpenClicked() = Unit

    override fun onTileDropped() = Unit

    override fun onAcceptClicked() = Unit

    override fun onHangUpClicked() = Unit

    override fun onMuteClicked() = Unit

    override fun onSpeakerClicked() = Unit

    override fun onChatClicked() = Unit

    override fun onCallAgainClicked() = Unit

    override fun onVoiceMessageClicked() = Unit

    override fun onCloseClicked() = Unit
}
