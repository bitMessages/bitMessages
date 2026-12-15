package com.yet1other.bit.database.driver

import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.test.Test
import kotlin.test.assertFalse
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

/** The emergency wipe's database step with the posix calls the app uses on iOS. */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseFilesTest {

    @Test
    fun deletes_the_database_and_its_side_files_and_succeeds_when_they_are_gone() {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        val files = NSFileManager.defaultManager
        files.createDirectoryAtPath(dir, true, null, null)
        val path = "$dir/$DATABASE_NAME"
        DATABASE_FILE_SUFFIXES.forEach { files.createFileAtPath(path + it, null, null) }

        deleteDatabaseFiles(path)
        deleteDatabaseFiles(path)

        DATABASE_FILE_SUFFIXES.forEach { assertFalse(files.fileExistsAtPath(path + it), "app.db$it") }
        files.removeItemAtPath(dir, null)
    }
}
