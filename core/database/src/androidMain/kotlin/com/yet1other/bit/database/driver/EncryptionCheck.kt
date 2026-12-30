package com.yet1other.bit.database.driver

import android.content.Context
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.storage.DefaultStorageDao
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * For app/androidApp/check-minified.sh, on an emulator: the encrypted database as R8 leaves it, which calls SQLCipher's classes by name from C. It
 * makes a database of its own in the cache, never `app.db`, and says what is wrong, or null. No other code calls it, so R8 takes it out of the app.
 */
fun checkEncryption(context: Context): String? {
    val folder = File(context.cacheDir, "encryption-check").apply { deleteRecursively(); mkdirs() }
    val path = File(folder, "check.db").path
    fun onDisk() = FileOnDisk(File(path)) { at, key -> readOnly(at, key) { it.version.toLong() } }
    val right = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 1 })
    val wrong = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 2 })
    try {
        encryptedDriver(context, path, right).use { driver ->
            driver.execute(null, "INSERT INTO setting(key, value) VALUES ('$MARK', '$MARK')", 0)
            val pragmas = listOf("foreign_keys", "synchronous", "journal_mode", "auto_vacuum").map { driver.first("PRAGMA $it") }
            if (pragmas != listOf("1", "2", "wal", "2")) return "the connection has $pragmas"
            givesNothingBack(driver)?.let { return it }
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

/** The pragma that gives pages back is no query and no change to Android's classes, so only a phone or an emulator can say that it works. */
private fun givesNothingBack(driver: SqlDriver): String? {
    fun bytes() = driver.first("PRAGMA page_count")?.toLong() ?: 0
    driver.execute(null, "INSERT INTO setting(key, value) VALUES ('big', hex(zeroblob(2000000)))", 0)
    val full = bytes()
    driver.execute(null, "DELETE FROM setting WHERE key = 'big'", 0)
    var done: Result<Unit>? = null
    val dispatchers = AppDispatchers(io = Dispatchers.Default)
    val over = CountDownLatch(1)
    suspend { DefaultStorageDao(AppDatabase(driver), driver, dispatchers).giveBack() }.startCoroutine(Continuation(EmptyCoroutineContext) {
        done = it
        over.countDown()
    })
    over.await(20, TimeUnit.SECONDS)
    val free = driver.first("PRAGMA freelist_count")
    return if (done?.isSuccess == true && free == "0" && bytes() < full / 2) null else "no space given back: $done, $free free, $full -> ${bytes()} pages"
}

private inline fun <T> SqlDriver.use(block: (SqlDriver) -> T): T = try {
    block(this)
} finally {
    close()
}

private fun SqlDriver.first(sql: String): String? =
    executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

private const val MARK = "MARK-IN-THE-CLEAR"
