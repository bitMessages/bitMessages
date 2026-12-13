package com.yet1other.bit.domain.settings

import kotlinx.coroutines.flow.Flow

/** C10 Appearance: Same as system, Light, Dark. */
enum class ThemeMode { System, Light, Dark }

/** C10 About. */
data class AboutInfo(val version: String, val protocolVersion: Int)

/** The app version as the platform names it (Android versionName, iOS CFBundleShortVersionString). */
data class AppVersion(val name: String)

/** Each choice is one `setting` row (architecture §6.1): the theme, read receipts and the typing indicator. */
interface SettingsRepository {
    val theme: Flow<ThemeMode>

    suspend fun setTheme(mode: ThemeMode)

    /**
     * C10 Privacy, on by default. Both ways, as in Telegram: off, this phone sends no read receipts and shows no
     * Read status on its own messages (they show Delivered).
     */
    val readReceipts: Flow<Boolean>

    suspend fun setReadReceipts(on: Boolean)

    /** C10 Privacy, on by default. Both ways, as in Signal: off, this phone sends no typing and shows none. */
    val typingIndicator: Flow<Boolean>

    suspend fun setTypingIndicator(on: Boolean)

    val about: AboutInfo
}
