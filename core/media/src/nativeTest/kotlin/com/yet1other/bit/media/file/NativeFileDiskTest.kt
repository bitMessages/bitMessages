package com.yet1other.bit.media.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID

@OptIn(ExperimentalForeignApi::class)
class NativeFileDiskTest : FileDiskTest() {
    private val folder = NSTemporaryDirectory() + NSUUID().UUIDString
    override val disk = NativeFileDisk(folder, "$folder/caches").also { it.makeFolder(folder) }

    @Test
    fun theFolderIsInNoBackup() {
        disk.makeFolder(disk.files)
        assertEquals(true, excluded())
    }

    /** The app may have ended between the two steps, or something took the mark away. */
    @Test
    fun aFolderThatIsThereIsTakenOutOfTheBackupToo() {
        NSFileManager.defaultManager.createDirectoryAtPath(
            disk.files,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        assertEquals(false, excluded())
        disk.makeFolder(disk.files)
        assertEquals(true, excluded())
    }

    private fun excluded(): Boolean? =
        NSURL.fileURLWithPath(disk.files)
            .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
            .let { (it?.get(NSURLIsExcludedFromBackupKey) as? NSNumber)?.boolValue }
}
