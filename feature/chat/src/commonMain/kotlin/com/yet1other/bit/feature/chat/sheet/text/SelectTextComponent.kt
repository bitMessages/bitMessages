package com.yet1other.bit.feature.chat.sheet.text

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/** One message's text on a sheet, to select a part of it. The system's own selection menu copies it. */
interface SelectTextComponent {
    val model: Value<Model>

    /** The scrim, a swipe down or back. */
    fun onDismissed()

    data class Model(val text: String)

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, text: String, onDismissed: () -> Unit): SelectTextComponent
    }
}
