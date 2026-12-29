package com.yet1other.bit.database.driver

import android.content.Context
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import java.io.File

/**
 * For app/androidApp/check-minified.sh, on an emulator: the encrypted database as R8 leaves it, which calls SQLCipher's classes by name from C. It
 * makes a database of its own in the cache, never `app.db`, and says what is wrong, or null. No other code calls it, so R8 takes it out of the app.
 */
fun checkEncryption(context: Context): String? {
    val folder = File(context.cacheDir, "encryption-check").apply { deleteRecursively(); mkdirs() }
    val path = File(folder, "check.db").path
    fun onDisk() = FileOnDisk(File(path)) { at, key -> openReadOnly(at, key).use { it.version.toLong() } }
    val right = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 1 })
    val wrong = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 2 })
    try {
        encryptedDriver(context, path, right).use { driver ->
            driver.execute(null, "INSERT INTO setting(key, value) VALUES ('$MARK', '$MARK')", 0)
            val pragmas = listOf("foreign_keys", "synchronous", "journal_mode", "auto_vacuum").map { driver.first("PRAGMA $it") }
            if (pragmas != listOf("1", "2", "wal", "2")) return "the connection has $pragmas"
        }
        if (folder.listFiles().orEmpty().any { MARK in it.readBytes().decodeToString() }) return "a text is there in the clear"
        val header = onDisk().header()
        if (header != DatabaseHeader.ENCRYPTED) return "the header is $header"

        encryptedDriver(context, path, right).use { driver ->
            if (driver.first("SELECT value FROM setting WHERE key = '$MARK'") != MARK) return "the row is not there after a reopen"
        }
        if (onDisk().version(right) !is StoredVersion.Found) return "the right key is refused"
        if (onDisk().version(wrong) != StoredVersion.Unreadable) return "a wrong key is not refused"

        val opened = runCatching { encryptedDriver(context, path, wrong).use { it.first("PRAGMA user_version") } }
        if (opened.isSuccess) return "the driver opens with a wrong key"
        val error = generateSequence(opened.exceptionOrNull()) { it.cause }.joinToString { it.toString() }
        if ("0202" in error) return "the key is in the error"
        if (onDisk().version(right) !is StoredVersion.Found) return "a wrong key has harmed the file"
        return null
    } finally {
        folder.deleteRecursively()
    }
}

private inline fun <T> SqlDriver.use(block: (SqlDriver) -> T): T = try {
    block(this)
} finally {
    close()
}

private fun SqlDriver.first(sql: String): String? =
    executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

private const val MARK = "MARK-IN-THE-CLEAR"
