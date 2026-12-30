package com.yet1other.bit.database.driver

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.refTo
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.posix.ENOENT
import platform.posix.errno
import platform.posix.fclose
import platform.posix.ferror
import platform.posix.fopen
import platform.posix.fread

/**
 * `app.db` of the app, asked at launch before the graph exists. The wipe must not ask for its [DatabaseFile.header]
 * while the driver is open: closing the file drops the locks that SQLite has on it in this process.
 */
fun nativeDatabaseFile(): DatabaseFile = FileOnDisk(nativeDatabasePath())

/**
 * Where NativeSqliteDriver keeps [DATABASE_NAME]: Application Support/databases. Built here because sqliter's own
 * `DatabaseFileContext.databasePath` creates the folder; asking writes nothing. A native test keeps the two equal.
 */
internal fun nativeDatabasePath(): String = "${nativeDatabaseFolder()}/$DATABASE_NAME"

internal fun nativeDatabaseFolder(): String {
    val support =
        NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
    return "$support/databases"
}

internal class FileOnDisk(private val path: String) : DatabaseFile {

    /** Opened and closed before SQLite has the file: closing it later would drop SQLite's locks. */
    @OptIn(ExperimentalForeignApi::class)
    override fun header(): DatabaseHeader {
        val file = fopen(path, "rb") ?: return if (errno == ENOENT) DatabaseHeader.MISSING else DatabaseHeader.REFUSED
        try {
            val start = ByteArray(DatabaseHeader.SIZE)
            val read = fread(start.refTo(0), 1u, start.size.toULong(), file).toInt()
            return if (ferror(file) != 0) DatabaseHeader.REFUSED else DatabaseHeader.of(start.copyOf(read))
        } finally {
            fclose(file)
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    override fun version(key: DatabaseKey): StoredVersion =
        try {
            StoredVersion.Found(readOnly(path, key) { rows(it, "PRAGMA user_version") }.single().single()!!.toLong())
        } catch (e: SqliteRefused) {
            StoredVersion.ofError(e.code)
        }
}
