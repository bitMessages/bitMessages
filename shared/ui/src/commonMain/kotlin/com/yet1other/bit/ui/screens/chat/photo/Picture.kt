package com.yet1other.bit.ui.screens.chat.photo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import com.yet1other.bit.domain.chat.model.MessageKey

internal sealed interface Picture {
    data object Loading : Picture

    data object Missing : Picture

    /** [wasReady]: it was in memory. */
    class Here(val image: ImageBitmap, val wasReady: Boolean) : Picture
}

/** [wanted] false: the photo is covered, not all here or broken, and nothing is read. */
@Composable
internal fun rememberPicture(key: MessageKey, size: IntSize, wanted: Boolean): Picture {
    val pictures = LocalPhotoPictures.current
    if (!wanted || pictures == null) return Picture.Loading
    var picture by
        remember(key, size, pictures) {
            mutableStateOf(pictures.ready(key, size)?.let { Picture.Here(it, wasReady = true) } ?: Picture.Loading)
        }
    LaunchedEffect(key, size, pictures) {
        if (picture !is Picture.Here)
            picture = pictures.load(key, size)?.let { Picture.Here(it, wasReady = false) } ?: Picture.Missing
    }
    return picture
}
