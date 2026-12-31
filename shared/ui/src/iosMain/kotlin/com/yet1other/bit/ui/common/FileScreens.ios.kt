package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.files.FilePlace
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSURL
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewControllerDelegateProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSInteger
import platform.darwin.NSObject
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.open
import platform.posix.read
import platform.posix.write

@Composable
internal actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit): () -> Unit = {
    val delegate = DocumentDelegate { onPicked(UrlFile(it)) }
    SystemScreen.open(delegate) {
        // Not as a copy: the system would copy all of a large file first. UTTypeData is a file, not a folder that looks
        // like one.
        UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData), asCopy = false).also {
            it.delegate = delegate
        }
    }
}

private class DocumentDelegate(private val onPicked: (NSURL) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        SystemScreen.ended(this)
        didPickDocumentsAtURLs.filterIsInstance<NSURL>().firstOrNull()?.let(onPicked)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = SystemScreen.ended(this)
}

/** A file of another app or of iCloud Drive, which the coordinator downloads first. */
@OptIn(ExperimentalForeignApi::class)
internal class UrlFile(private val url: NSURL) : PickedFile {
    override suspend fun copyTo(path: String): FileCopy {
        val scoped = url.startAccessingSecurityScopedResource()
        try {
            var size: Long? = null
            // The block runs before this returns, or not at all when the file cannot be had.
            NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(url, options = 0u, error = null) { at ->
                size = at?.path?.let { copyAtMost(it, path, FileLimits.MAX_BYTES) }
            }
            val done = size ?: return FileCopy.Unreadable
            return if (done > FileLimits.MAX_BYTES) FileCopy.TooLarge else FileCopy.Done(url.lastPathComponent, done)
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
    }
}

/**
 * How much was read: more than [most] when there is more, and then it stopped there. Null when it cannot be read or
 * written. No size is asked for.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun copyAtMost(from: String, to: String, most: Long): Long? {
    val source = open(from, O_RDONLY)
    if (source < 0) return null
    val target = open(to, O_WRONLY or O_CREAT or O_TRUNC, OWNER_READ_WRITE)
    try {
        if (target < 0) return null
        val buffer = ByteArray(16 * 1024)
        var done = 0L
        return buffer.usePinned { bytes ->
            while (done <= most) {
                val count = read(source, bytes.addressOf(0), buffer.size.convert())
                if (count < 0) return null
                if (count == 0L) break
                done += count
                if (done > most) break
                var written = 0
                while (written < count) {
                    val now = write(target, bytes.addressOf(written), (count - written).convert())
                    if (now <= 0) return null
                    written += now.toInt()
                }
            }
            done
        }
    } finally {
        close(source)
        if (target >= 0) close(target)
    }
}

/** 0600. A plain Int, since open() takes its mode as a C variadic argument. */
private const val OWNER_READ_WRITE: Int = 384

@Composable
internal actual fun rememberFileOpener(): (path: String) -> Boolean = { path ->
    val source = PreviewSource(path)
    if (QLPreviewController.canPreviewItem(source.item)) {
        SystemScreen.open(source) {
            QLPreviewController().also {
                it.dataSource = source
                it.delegate = source
            }
        }
        true
    } else {
        false
    }
}

private class PreviewSource(path: String) :
    NSObject(), QLPreviewControllerDataSourceProtocol, QLPreviewControllerDelegateProtocol {
    val item = PreviewItem(NSURL.fileURLWithPath(path))

    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): NSInteger = 1

    override fun previewController(
        controller: QLPreviewController,
        previewItemAtIndex: NSInteger,
    ): QLPreviewItemProtocol = item

    override fun previewControllerDidDismiss(controller: QLPreviewController) = SystemScreen.ended(this)
}

private class PreviewItem(private val url: NSURL) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
}

/** The system copies the file to the place itself, under its own name. */
@Composable
internal actual fun rememberFileSaver(
    onChosen: (MessageKey, FilePlace) -> Unit,
): (key: MessageKey, path: String, name: String) -> Unit = { key, path, _ ->
    val delegate = DocumentDelegate { onChosen(key) { true } }
    SystemScreen.open(delegate) {
        UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true).also {
            it.delegate = delegate
        }
    }
}
