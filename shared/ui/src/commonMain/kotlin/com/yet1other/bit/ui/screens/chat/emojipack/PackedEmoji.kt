package com.yet1other.bit.ui.screens.chat.emojipack

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Images for the emoji in [text] from the optional emoji pack, one per emoji, or null to draw [text] with the system
 * emoji font: while loading, without a pack, when any part of [text] has no image, and always on iOS.
 * Only Android reads a pack (docs/licenses/emoji-pack.md); the repository ships none.
 */
@Composable
internal expect fun rememberPackedEmoji(text: String): List<ImageBitmap>?
