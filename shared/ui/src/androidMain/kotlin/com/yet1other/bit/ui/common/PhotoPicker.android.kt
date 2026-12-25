package com.yet1other.bit.ui.common

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.yet1other.bit.feature.chat.photos.PickedPhoto
import java.io.File
import java.io.IOException

@Composable
internal actual fun rememberPhotoPicker(most: Int, onPicked: (List<PickedPhoto>) -> Unit): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val launcher = rememberLauncherForActivityResult(PickMultipleVisualMedia(most)) { uris ->
        onPicked(uris.map { UriPhoto(resolver, it) })
    }
    return {
        try {
            launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            // Without the photo picker it asks for the file picker, and a phone may have neither.
            onPicked(emptyList())
        }
    }
}

internal class UriPhoto(private val resolver: ContentResolver, private val uri: Uri) : PickedPhoto {
    override suspend fun copyTo(path: String): Boolean = try {
        resolver.openInputStream(uri)?.use { from -> File(path).outputStream().use { from.copyTo(it) } } != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        // The right to read it ends with the task that picked it.
        false
    }
}
