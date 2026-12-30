package com.yet1other.bit.feature.tab.settings.page.appearance

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.domain.settings.model.ColorPalette
import com.yet1other.bit.domain.settings.model.MessageTextSize
import com.yet1other.bit.domain.settings.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: starts on [model] (the design's "look" state: Ridges) and every choice applies.
 */
class PreviewAppearanceComponent(
    model: AppearanceComponent.Model = Design,
) : AppearanceComponent {

    private val state = MutableValue(model)
    override val model: Value<AppearanceComponent.Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onThemeSelected(mode: ThemeMode) = state.update { it.copy(theme = mode) }

    override fun onPureBlackToggled(on: Boolean) = state.update { it.copy(pureBlack = on) }

    override fun onWallpaperColorsToggled(on: Boolean) = state.update { it.copy(wallpaperColors = on) }

    override fun onPaletteSelected(palette: ColorPalette) = state.update {
        if (it.wallpaperColors) it else it.copy(palette = palette)
    }

    override fun onTextSizeSelected(size: MessageTextSize) = state.update { it.copy(messageTextSize = size) }

    override fun onBackgroundSelected(background: ChatBackground) = state.update {
        it.copy(chatBackground = background)
    }

    override fun onMoreBackgroundsClicked() = Unit

    override fun onBackClicked() = Unit

    companion object {
        val Design =
            AppearanceComponent.Model(
                theme = ThemeMode.System,
                pureBlack = false,
                wallpaperColors = false,
                palette = ColorPalette.BitMessages,
                messageTextSize = MessageTextSize.Default,
                chatBackground = ChatBackground.Ridges,
            )
    }
}
