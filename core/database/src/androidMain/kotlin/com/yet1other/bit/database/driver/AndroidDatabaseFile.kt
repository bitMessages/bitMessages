package com.yet1other.bit.database.driver

import android.content.Context
import android.database.Cursor
import com.yet1other.bit.database.failure.databaseCode
import java.io.File
import java.io.IOException
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * `app.db` of the app, asked at launch before the graph exists. The wipe must not ask for its [DatabaseFile.header]
 * while the driver is open: closing the file drops the locks that SQLite has on it in this process.
 */
fun androidDatabaseFile(context: Context): DatabaseFile =
    FileOnDisk(context.getDatabasePath(DATABASE_NAME)) { path, key ->
        readOnly(path, key) { it.version.toLong() }
    }

/** [readVersion] is SQLCipher in the app; the tests on the host have no Android library to load. */
internal class FileOnDisk(
    private val file: File,
    private val readVersion: (path: String, key: DatabaseKey) -> Long,
) : DatabaseFile {

    override fun header(): DatabaseHeader =
        try {
            if (!file.exists()) DatabaseHeader.MISSING
            else DatabaseHeader.of(file.inputStream().use { it.readNBytesCompat(DatabaseHeader.SIZE) })
        } catch (_: IOException) {
            DatabaseHeader.REFUSED
        }

    override fun version(key: DatabaseKey): StoredVersion =
        try {
            StoredVersion.Found(readVersion(file.path, key))
        } catch (e: IllegalStateException) {
            // A build without the cipher: a mistake of ours, not a state of the file.
            throw e
        } catch (e: Exception) {
            StoredVersion.ofError(e.databaseCode())
        }
}

/** `InputStream.readNBytes` is there from Android 13 on. */
private fun java.io.InputStream.readNBytesCompat(size: Int): ByteArray {
    val bytes = ByteArray(size)
    var read = 0
    while (read < size) {
        val count = read(bytes, read, size - read)
        if (count < 0) break
        read += count
    }
    return bytes.copyOf(read)
}

/**
 * Without SQLiteOpenHelper there is no onUpgrade or onDowngrade step. A read-only connection sets no journal mode,
 * writes no locale table and does not checkpoint the WAL on close. The error handler does nothing, so a damaged file
 * stays as it is.
 */
internal fun <T> readOnly(path: String, key: DatabaseKey, read: (SQLiteDatabase) -> T): T {
    loadSqlCipher()
    // The library keeps this very array for the connections it opens, so it is cleared after the close and not before.
    val raw = key.raw()
    try {
        val database =
            SQLiteDatabase.openDatabase(
                path,
                raw,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                KeepsTheFile,
                null,
            )
        return database.use {
            checkCipher(it.rawQuery("PRAGMA cipher_version", null as Array<String>?).use(Cursor::firstText))
            read(it)
        }
    } finally {
        raw.fill(0)
    }
}

internal fun Cursor.firstText(): String? = if (moveToFirst()) getString(0) else null

/** Zetetic's classes need their library before the first of them is used. Loaded again it does nothing. */
internal fun loadSqlCipher() = System.loadLibrary("sqlcipher")
