package com.yet1other.bit.ui.screens.chat.emojipack

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberPackedEmoji(text: String): List<ImageBitmap>? {
    val context = LocalContext.current
    val images by produceState<List<ImageBitmap>?>(null, text, context) {
        value = withContext(Dispatchers.IO) { EmojiPack.images(context, text)?.map { it.asImageBitmap() } }
    }
    return images
}
