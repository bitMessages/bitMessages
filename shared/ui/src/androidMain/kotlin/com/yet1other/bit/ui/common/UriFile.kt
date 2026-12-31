package com.yet1other.bit.ui.common

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException

/**
 * What [open] gives, under the name of [name]. Any app can be behind both, with any exception: then the file cannot be
 * read, or has no name.
 */
internal class UriFile(private val name: () -> String?, private val open: () -> InputStream?) : PickedFile {
    constructor(
        resolver: ContentResolver,
        uri: Uri,
    ) : this(
        name = {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        },
        open = { resolver.openInputStream(uri) },
    )

    override suspend fun copyTo(path: String): FileCopy {
        val size =
            orNull {
                open()?.use { from -> File(path).outputStream().use { from.copyAtMost(it, FileLimits.MAX_BYTES) } }
            } ?: return FileCopy.Unreadable
        return if (size > FileLimits.MAX_BYTES) FileCopy.TooLarge else FileCopy.Done(orNull(name), size)
    }
}

/** How much was read: more than [most] when there is more, and then it stopped there. */
private fun InputStream.copyAtMost(to: OutputStream, most: Long): Long {
    val buffer = ByteArray(16 * 1024)
    var done = 0L
    while (done <= most) {
        val read = read(buffer)
        if (read < 0) break
        done += read
        if (done <= most) to.write(buffer, 0, read)
    }
    return done
}

/** SecurityException too: the right to read or write ends with the task that got it. */
internal inline fun <T> orNull(block: () -> T?): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
