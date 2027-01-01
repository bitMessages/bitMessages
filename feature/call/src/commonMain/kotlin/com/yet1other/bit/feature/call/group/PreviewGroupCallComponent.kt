package com.yet1other.bit.feature.call.group

import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.feature.call.group.GroupCallComponent.Model
import com.yet1other.bit.feature.call.group.GroupCallComponent.Sheet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For Compose previews and UI tests. */
class PreviewGroupCallComponent(model: Model, speaking: Set<Int> = emptySet()) : GroupCallComponent {

    override val model: Value<Model> = MutableValue(model)
    override val speaking: StateFlow<Set<Int>> = MutableStateFlow(speaking)
    override val sheetSlot: Value<ChildSlot<*, Sheet>> = MutableValue(ChildSlot<Unit, Sheet>())
    override val backHandler: BackHandler = BackDispatcher()

    override fun onMinimizeClicked() = Unit

    override fun onOpenClicked() = Unit

    override fun onTileDropped() = Unit

    override fun onLeaveClicked() = Unit

    override fun onMuteClicked() = Unit

    override fun onSpeakerClicked() = Unit

    override fun onChatClicked() = Unit

    override fun onAgainClicked() = Unit

    override fun onCloseClicked() = Unit
}
