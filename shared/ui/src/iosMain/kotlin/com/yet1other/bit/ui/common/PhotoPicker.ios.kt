package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.chat.photos.PickedPhoto
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSItemProvider
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerConfigurationSelectionOrdered
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.darwin.NSObject

@Composable
internal actual fun rememberPhotoPicker(most: Int, onPicked: (List<PickedPhoto>) -> Unit): () -> Unit {
    return {
        val delegate = PickerDelegate(onPicked)
        SystemScreen.open(delegate) {
            val configuration =
                PHPickerConfiguration().apply {
                    selectionLimit = most.toLong()
                    selection = PHPickerConfigurationSelectionOrdered
                    filter = PHPickerFilter.imagesFilter
                    // As it is in the library: the encoder reads HEIC, and the system would make a JPEG of it first.
                    preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
                }
            val picker = PHPickerViewController(configuration)
            picker.delegate = delegate
            picker
        }
    }
}

private class PickerDelegate(private val onPicked: (List<PickedPhoto>) -> Unit) :
    NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        SystemScreen.ended(this)
        onPicked(didFinishPicking.filterIsInstance<PHPickerResult>().map { ProviderPhoto(it.itemProvider) })
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class ProviderPhoto(private val provider: NSItemProvider) : PickedPhoto {
    /**
     * Not cancellable: the system's file is there only during the call back, and nobody would delete a copy that comes
     * later.
     */
    override suspend fun copyTo(path: String): Boolean = suspendCoroutine { done ->
        provider.loadFileRepresentationForTypeIdentifier(IMAGE) { url, _ ->
            val from = url?.path
            done.resume(from != null && NSFileManager.defaultManager.copyItemAtPath(from, path, error = null))
        }
    }

    companion object {
        const val IMAGE = "public.image"
    }
}
