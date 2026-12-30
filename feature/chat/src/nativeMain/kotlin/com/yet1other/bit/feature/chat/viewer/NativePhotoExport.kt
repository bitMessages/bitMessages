package com.yet1other.bit.feature.chat.viewer

import com.yet1other.bit.common.AppDispatchers
import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary

/** [PhotoExport] through the photo library, asking only to add; the copies are in [folder]. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class NativePhotoExport(private val folder: String, private val dispatchers: AppDispatchers) : PhotoExport {
    private val files = NSFileManager.defaultManager
    private var last = 0

    override suspend fun save(jpeg: ByteArray): SaveResult {
        val allowed = suspendCancellableCoroutine { done ->
            PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
                done.resume(status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited)
            }
        }
        if (!allowed) return SaveResult.NotAllowed
        val data = jpeg.toData()
        return suspendCancellableCoroutine { done ->
            PHPhotoLibrary.sharedPhotoLibrary()
                .performChanges(
                    changeBlock = {
                        // The bytes as they are: an image would be encoded again.
                        PHAssetCreationRequest.creationRequestForAsset()
                            .addResourceWithType(PHAssetResourceTypePhoto, data = data, options = null)
                    },
                    completionHandler = { saved, _ -> done.resume(if (saved) SaveResult.Saved else SaveResult.Failed) },
                )
        }
    }

    override suspend fun copy(jpeg: ByteArray): String? =
        withContext(dispatchers.io) {
            clean()
            files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
            val path = "$folder/photo-${++last}.jpg"
            path.takeIf { jpeg.toData().writeToFile(path, atomically = true) }
        }

    override fun delete(path: String) {
        files.removeItemAtPath(path, error = null)
    }

    override fun clean() {
        files.contentsOfDirectoryAtPath(folder, error = null)?.forEach {
            files.removeItemAtPath("$folder/$it", error = null)
        }
    }

    private fun ByteArray.toData(): NSData = usePinned {
        NSData.create(bytes = it.addressOf(0), length = size.toULong())
    }
}
