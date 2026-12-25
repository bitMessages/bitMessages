package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.yet1other.bit.feature.chat.photos.PickedPhoto
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.Foundation.NSItemProvider
import platform.Foundation.writeToFile
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIPasteboard
import platform.darwin.NSObject

/** The system asks for the camera itself the first time, with the text of Info.plist. Refused, it would show a black picture. */
@Composable
internal actual fun rememberPhotoCamera(onTaken: (PickedPhoto) -> Unit, onUnavailable: () -> Unit): (() -> Unit)? {
    val taken by rememberUpdatedState(onTaken)
    // The camera does not hold on to it.
    val delegate = remember { CameraDelegate { taken(it) } }
    val hasCamera = remember { UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera) }
    if (!hasCamera) return null
    return open@{
        when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusDenied, AVAuthorizationStatusRestricted -> return@open onUnavailable()
        }
        val screen = appScreen()
        if (screen != null && screen.presentedViewController == null) {
            val camera = UIImagePickerController()
            camera.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
            camera.delegate = delegate
            screen.presentViewController(camera, animated = true, completion = null)
        }
    }
}

private class CameraDelegate(private val onTaken: (PickedPhoto) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)?.let { onTaken(TakenPhoto(it)) }
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) =
        picker.dismissViewControllerAnimated(true, completion = null)
}

/** In memory until it is copied; the encoder makes the small JPEG from the copy. */
private class TakenPhoto(private val image: UIImage) : PickedPhoto {
    override suspend fun copyTo(path: String): Boolean = UIImageJPEGRepresentation(image, QUALITY)?.writeToFile(path, atomically = false) == true

    private companion object {
        const val QUALITY = 0.95
    }
}

@Composable
internal actual fun rememberPhotoClipboard(): PhotoClipboard = SystemPhotoClipboard

private object SystemPhotoClipboard : PhotoClipboard {
    override fun hasPhotos(): Boolean = UIPasteboard.generalPasteboard.hasImages

    /** What the system asks the user about is the reading, in [ProviderPhoto.copyTo]. */
    override fun photos(): List<PickedPhoto> = UIPasteboard.generalPasteboard.itemProviders.filterIsInstance<NSItemProvider>()
        .filter { it.hasItemConformingToTypeIdentifier(ProviderPhoto.IMAGE) }
        .map(::ProviderPhoto)
}
