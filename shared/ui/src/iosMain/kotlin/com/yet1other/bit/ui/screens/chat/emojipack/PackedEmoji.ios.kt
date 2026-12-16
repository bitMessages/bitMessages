package com.yet1other.bit.ui.screens.chat.emojipack

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** iOS draws emoji with Apple Color Emoji, the system font, so it reads no pack. */
@Composable
internal actual fun rememberPackedEmoji(text: String): List<ImageBitmap>? = null
