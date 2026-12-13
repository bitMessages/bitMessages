package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable

/**
 * True while a screen reader runs (TalkBack, VoiceOver). Things that hide on scroll stay put then
 * (design N6: the floating tab bar never hides with a screen reader on). Follows the setting while the app runs.
 */
@Composable
internal expect fun rememberScreenReaderOn(): Boolean

/**
 * True when the platform asks for less transparency (iOS Reduce Transparency). Glass surfaces turn solid then.
 * Android has no such setting; there Haze falls back to a solid tint by itself where blur is missing (11 and lower).
 */
@Composable
internal expect fun rememberReduceTransparency(): Boolean
