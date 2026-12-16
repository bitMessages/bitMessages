package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit

/**
 * Plays [emoji]'s animation once at [size] when the app has one and motion is allowed, and returns true; returns
 * false (drawing nothing) otherwise, so the caller shows the emoji as text.
 */
@Composable
internal fun AnimatedEmoji(emoji: String, size: TextUnit, modifier: Modifier = Modifier): Boolean = false
