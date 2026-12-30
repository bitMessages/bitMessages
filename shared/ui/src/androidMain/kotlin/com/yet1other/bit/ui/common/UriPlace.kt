package com.yet1other.bit.ui.common

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.yet1other.bit.feature.chat.files.FilePlace
import java.io.File
import java.io.IOException
import java.io.OutputStream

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
