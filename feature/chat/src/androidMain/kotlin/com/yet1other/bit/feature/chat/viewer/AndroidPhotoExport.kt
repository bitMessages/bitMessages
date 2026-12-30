package com.yet1other.bit.feature.chat.viewer

import android.content.ContentResolver
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import com.yet1other.bit.common.AppDispatchers
import java.io.File
import java.io.IOException
import kotlinx.coroutines.withContext

/**
 * [PhotoExport] through the media store, which needs no permission for what the app adds; the copies are in [folder].
 */
internal class AndroidPhotoExport(
    private val resolver: ContentResolver,
    private val folder: File,
    private val dispatchers: AppDispatchers,
) : PhotoExport {
    private var last = 0

    override suspend fun save(jpeg: ByteArray): SaveResult =
        withContext(dispatchers.io) {
            val values =
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "photo.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/bitMessages")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            val uri =
                try {
                    resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                } catch (_: RuntimeException) {
                    // No shared storage right now, or the phone's own media store refuses.
                    null
                } ?: return@withContext SaveResult.Failed
            val written =
                try {
                    resolver.openOutputStream(uri)?.use { it.write(jpeg) } != null &&
                        resolver.update(
                            uri,
                            ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                            null,
                            null,
                        ) == 1
                } catch (_: IOException) {
                    false
                } catch (_: RuntimeException) {
                    false
                }
            if (written) return@withContext SaveResult.Saved
            resolver.delete(uri, null, null)
            SaveResult.Failed
        }

    override suspend fun copy(jpeg: ByteArray): String? =
        withContext(dispatchers.io) {
            clean()
            folder.mkdirs()
            val file = File(folder, "photo-${++last}.jpg")
            try {
                file.writeBytes(jpeg)
                file.path
            } catch (_: IOException) {
                file.delete()
                null
            }
        }

    override fun delete(path: String) {
        File(path).delete()
    }

    override fun clean() {
        folder.listFiles()?.forEach { it.deleteRecursively() }
    }
}
