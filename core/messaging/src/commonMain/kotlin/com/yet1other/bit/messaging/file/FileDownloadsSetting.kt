package com.yet1other.bit.messaging.file

import com.yet1other.bit.domain.storage.model.FileDownloads

/**
 * The row of `setting` that says which files come without a tap (ADR-063 §5). `:core:data` writes it. What cannot be
 * read is a tap.
 */
object FileDownloadsSetting {
    const val KEY = "file_downloads"

    fun valueOf(downloads: FileDownloads): String =
        when (downloads) {
            FileDownloads.AfterTap -> "tap"
            FileDownloads.Verified -> "verified"
            FileDownloads.Known -> "known"
        }

    fun of(value: String?): FileDownloads =
        FileDownloads.entries.firstOrNull { valueOf(it) == value } ?: FileDownloads.AfterTap
}
