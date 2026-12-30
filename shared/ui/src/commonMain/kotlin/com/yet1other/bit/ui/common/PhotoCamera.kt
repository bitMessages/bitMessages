package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.chat.photos.PickedPhoto

/**
 * Opens the system's camera for one photo, which stays out of the photo library; null on a phone without a camera.
 * [onTaken] is not called when it was cancelled. [onUnavailable]: the user does not let the app use the camera, or no
 * app takes a photo.
 */
@Composable
internal expect fun rememberPhotoCamera(onTaken: (PickedPhoto) -> Unit, onUnavailable: () -> Unit): (() -> Unit)?

/** The pictures on the clipboard. */
internal interface PhotoClipboard {
    /** Only looks at what kind it is: the system tells the user nothing. */
    fun hasPhotos(): Boolean

    /** The system may tell the user, or ask. */
    fun photos(): List<PickedPhoto>
}

@Composable internal expect fun rememberPhotoClipboard(): PhotoClipboard
