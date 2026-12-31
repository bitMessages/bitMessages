package com.yet1other.bit.domain.settings.model

import com.yet1other.bit.domain.settings.SettingsRepository

/**
 * C20 Appearance, apart from the theme (System, Light, Dark), which stays [SettingsRepository.theme].
 *
 * [wallpaperColors] is the Android 12+ dynamic colour; while it is on it wins over [palette], which stays stored.
 * [pureBlack] applies only when the theme is dark: the background goes #000 and raised surfaces stay a touch lighter.
 */
data class Appearance(
    val palette: ColorPalette = ColorPalette.BitMessages,
    val wallpaperColors: Boolean = false,
    val pureBlack: Boolean = false,
    val messageTextSize: MessageTextSize = MessageTextSize.Default,
    val chatBackground: ChatBackground = ChatBackground.Gradient,
)
