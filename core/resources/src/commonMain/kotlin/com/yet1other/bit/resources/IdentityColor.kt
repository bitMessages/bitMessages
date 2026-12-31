package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** One identity hue: avatar container and the initial on it. */
@Immutable data class IdentityColor(val container: Color, val onContainer: Color)
