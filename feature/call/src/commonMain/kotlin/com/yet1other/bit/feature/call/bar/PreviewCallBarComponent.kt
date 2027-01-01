package com.yet1other.bit.feature.call.bar

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.call.bar.CallBarComponent.Model

/** For Compose previews and UI tests. */
class PreviewCallBarComponent(model: Model = Model()) : CallBarComponent {
    override val model: Value<Model> = MutableValue(model)
}
