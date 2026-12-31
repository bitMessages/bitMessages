package com.yet1other.bit.domain.settings

import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.domain.settings.model.ColorPalette
import com.yet1other.bit.domain.settings.model.MessageTextSize
import kotlinx.coroutines.flow.Flow

/** Each choice is one `setting` row (architecture §6.1), like the theme. Only on this phone: nothing is sent. */
interface AppearanceRepository {
    /** The stored choices; an unknown or missing value reads as its default in [Appearance]. */
    val appearance: Flow<Appearance>

    suspend fun setPalette(palette: ColorPalette)

    suspend fun setWallpaperColors(on: Boolean)

    suspend fun setPureBlack(on: Boolean)

    suspend fun setMessageTextSize(size: MessageTextSize)

    suspend fun setChatBackground(background: ChatBackground)
}
