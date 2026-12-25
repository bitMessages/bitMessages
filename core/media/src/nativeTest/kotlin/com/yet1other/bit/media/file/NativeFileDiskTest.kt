package com.yet1other.bit.media.file

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalForeignApi::class)
class NativeFileDiskTest : FileDiskTest() {
    private val folder = NSTemporaryDirectory() + NSUUID().UUIDString
    override val disk = NativeFileDisk(folder, "$folder/caches").also { it.makeFolder(folder) }

    @Test
    fun theFolderIsInNoBackup() {
        disk.makeFolder(disk.files)
        val values = NSURL.fileURLWithPath(disk.files).resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        assertEquals(true, (values?.get(NSURLIsExcludedFromBackupKey) as? NSNumber)?.boolValue)
    }
}
