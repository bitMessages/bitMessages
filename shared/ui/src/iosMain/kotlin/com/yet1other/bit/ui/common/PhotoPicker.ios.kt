package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.yet1other.bit.feature.chat.photos.PickedPhoto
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
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@Composable
internal actual fun rememberPhotoPicker(most: Int, onPicked: (List<PickedPhoto>) -> Unit): () -> Unit {
    val picked by rememberUpdatedState(onPicked)
    // The picker does not hold on to it.
    val delegate = remember { PickerDelegate { picked(it) } }
    return {
        val screen = appScreen()
        // A second tap while the picker comes up.
        if (screen != null && screen.presentedViewController == null) {
            val configuration = PHPickerConfiguration().apply {
                selectionLimit = most.toLong()
                selection = PHPickerConfigurationSelectionOrdered
                filter = PHPickerFilter.imagesFilter
                // As it is in the library: the encoder reads HEIC, and the system would make a JPEG of it first.
                preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
            }
            val picker = PHPickerViewController(configuration)
            picker.delegate = delegate
            screen.presentViewController(picker, animated = true, completion = null)
        }
    }
}

/** Not Compose's LocalUIViewController: a chat in a test has none. */
internal fun appScreen(): UIViewController? = UIApplication.sharedApplication.connectedScenes
    .filterIsInstance<UIWindowScene>()
    .firstNotNullOfOrNull { it.keyWindow?.rootViewController }

private class PickerDelegate(private val onPicked: (List<PickedPhoto>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onPicked(didFinishPicking.filterIsInstance<PHPickerResult>().map { ProviderPhoto(it.itemProvider) })
    }
}

@OptIn(ExperimentalForeignApi::class)
private class ProviderPhoto(private val provider: NSItemProvider) : PickedPhoto {
    /** Not cancellable: the system's file is there only during the call back, and nobody would delete a copy that comes later. */
    override suspend fun copyTo(path: String): Boolean = suspendCoroutine { done ->
        provider.loadFileRepresentationForTypeIdentifier(IMAGE) { url, _ ->
            val from = url?.path
            done.resume(from != null && NSFileManager.defaultManager.copyItemAtPath(from, path, error = null))
        }
    }

    private companion object {
        const val IMAGE = "public.image"
    }
}
