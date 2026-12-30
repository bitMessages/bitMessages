package com.yet1other.bit.ui.common

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.files.FilePlace
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.cancellation.CancellationException

@Composable
internal actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    // The activity may be made again while the picker is open.
    var picking by rememberSaveable { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            picking = false
            if (uri != null) onPicked(UriFile(resolver, uri))
        }
    return open@{
        // A second tap while the picker comes up would open two.
        if (picking) return@open
        picking = true
        try {
            launcher.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            picking = false
            onPicked(PickedFile { FileCopy.Unreadable })
        }
    }
}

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
private inline fun <T> orNull(block: () -> T?): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

@Composable
internal actual fun rememberFileOpener(): (path: String) -> Boolean {
    val context = LocalContext.current
    return { path ->
        try {
            val view =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(context.sharedUri(path), typeOf(path))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(view)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            // An app that says it can, and lets nobody in.
            false
        }
    }
}

@Composable
internal actual fun rememberFileSaver(
    onChosen: (MessageKey, FilePlace) -> Unit,
): (key: MessageKey, path: String, name: String) -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    // The message, not the path: the copy may be gone when the user has chosen, or the app was made again.
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher =
        rememberLauncherForActivityResult(CreateNamed) { uri ->
            val key = saving
            saving = null
            if (uri != null && key != null) onChosen(MessageKey(key), UriPlace(resolver, uri))
        }
    return open@{ key, _, name ->
        if (saving != null) return@open
        saving = key.value
        try {
            launcher.launch(name)
        } catch (_: ActivityNotFoundException) {
            saving = null
            onChosen(key) { false }
        }
    }
}

/** [CreateDocument] with the type of the name it is given. */
private object CreateNamed : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent =
        CreateDocument(typeOf(input)).createIntent(context, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        CreateDocument("*/*").parseResult(resultCode, intent)
}

/**
 * The document at [open], which the system made new, or a file of the user that was there. After a failure [delete]
 * takes away what was written in part, and the empty one the system made; a file that was not touched stays. [empty]
 * throws when that cannot be told.
 */
internal class UriPlace(
    private val open: () -> OutputStream?,
    private val empty: () -> Boolean,
    private val delete: () -> Unit,
) : FilePlace {
    constructor(
        resolver: ContentResolver,
        uri: Uri,
    ) : this(
        // Truncated: the user may have chosen a file that was there.
        open = { resolver.openOutputStream(uri, "wt") },
        // Read, not asked for: an app may name no size, or a wrong one.
        empty = { (resolver.openInputStream(uri) ?: throw IOException()).use { it.read() < 0 } },
        delete = { DocumentsContract.deleteDocument(resolver, uri) },
    )

    override suspend fun save(copy: suspend () -> String?): Boolean {
        var begun = false
        // The copy is open before anything touches the document.
        val from = copy()?.let { path -> orNull { File(path).inputStream() } }
        val saved =
            from != null &&
                orNull {
                    from.use {
                        open()?.use { to ->
                            begun = true
                            from.copyTo(to)
                        }
                    }
                } != null
        if (!saved && (begun || orNull(empty) == true)) orNull { delete() }
        return saved
    }
}
