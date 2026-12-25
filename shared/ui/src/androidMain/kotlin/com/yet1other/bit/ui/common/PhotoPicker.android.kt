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
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException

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

/** What [open] gives, or null when there is nothing. Any app can be behind it, with any exception: then the picture cannot be read. */
internal class UriPhoto(private val open: () -> InputStream?) : PickedPhoto {
    constructor(resolver: ContentResolver, uri: Uri) : this({ resolver.openInputStream(uri) })

    override suspend fun copyTo(path: String): Boolean = try {
        open()?.use { from -> File(path).outputStream().use { from.copyTo(it) } } != null
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        // SecurityException too: the right to read it ends with the task that picked it.
        false
    }
}
