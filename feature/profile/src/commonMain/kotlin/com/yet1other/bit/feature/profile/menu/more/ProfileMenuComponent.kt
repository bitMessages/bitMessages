package com.yet1other.bit.feature.profile.menu.more

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/** The profile's more-options menu: "Remove verification" for a verified peer. */
interface ProfileMenuComponent {
    val model: Value<Model>

    fun onItemClicked(item: ProfileMenuItem)

    fun onDismissed()

    data class Model(val items: List<ProfileMenuItem>)

    enum class ProfileMenuItem {
        RemoveVerification,
    }

    sealed interface Output {
        data object Dismissed : Output

        data class ItemClicked(val item: ProfileMenuItem) : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            items: List<ProfileMenuItem>,
            onOutput: (Output) -> Unit,
        ): ProfileMenuComponent
    }
}
