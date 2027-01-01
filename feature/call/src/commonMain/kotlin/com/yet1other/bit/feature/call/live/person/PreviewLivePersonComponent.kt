package com.yet1other.bit.feature.call.live.person

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.call.live.person.LivePersonComponent.Model

/** For Compose previews and UI tests. */
class PreviewLivePersonComponent(model: Model) : LivePersonComponent {
    override val model: Value<Model> = MutableValue(model)

    override fun onMuteClicked() = Unit

    override fun onChatClicked() = Unit

    override fun onBlockClicked() = Unit

    override fun onDismissed() = Unit
}
