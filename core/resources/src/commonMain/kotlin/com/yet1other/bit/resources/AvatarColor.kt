package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** One avatar colour: the circle and what is drawn on it. [deep]: a dark circle with a light glyph. */
@Immutable data class AvatarColor(val container: Color, val onContainer: Color, val deep: Boolean)
