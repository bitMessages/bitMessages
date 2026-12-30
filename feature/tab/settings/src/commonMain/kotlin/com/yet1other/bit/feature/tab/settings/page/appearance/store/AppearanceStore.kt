package com.yet1other.bit.feature.tab.settings.page.appearance.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.domain.settings.model.ColorPalette
import com.yet1other.bit.domain.settings.model.MessageTextSize
import com.yet1other.bit.domain.settings.model.ThemeMode

internal interface AppearanceStore : Store<AppearanceStore.Intent, AppearanceStore.State, AppearanceStore.Label> {

    sealed interface Intent {
        data class SelectTheme(val mode: ThemeMode) : Intent

        data class SetPureBlack(val on: Boolean) : Intent

        data class SetWallpaperColors(val on: Boolean) : Intent

        data class SelectPalette(val palette: ColorPalette) : Intent

        data class SelectTextSize(val size: MessageTextSize) : Intent

        data class SelectBackground(val background: ChatBackground) : Intent
    }

    data class State(
        val theme: ThemeMode = ThemeMode.System,
        val appearance: Appearance = Appearance(),
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class ThemeLoaded(val theme: ThemeMode) : Msg

        data class AppearanceLoaded(val appearance: Appearance) : Msg
    }
}
