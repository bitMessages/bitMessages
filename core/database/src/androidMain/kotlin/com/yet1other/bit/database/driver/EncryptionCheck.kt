package com.yet1other.bit.database.driver

import android.content.Context
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.database.storage.DefaultStorageDao
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlinx.coroutines.Dispatchers

/**
 * For app/androidApp/check-minified.sh, on an emulator: the encrypted database as R8 leaves it, which calls SQLCipher's
 * classes by name from C. It makes a database of its own in the cache, never `app.db`, and says what is wrong, or null.
 * No other code calls it, so R8 takes it out of the app.
 */
fun checkEncryption(context: Context): String? {
    val folder =
        File(context.cacheDir, "encryption-check").apply {
            deleteRecursively()
            mkdirs()
        }
    val path = File(folder, "check.db").path
    fun onDisk() = FileOnDisk(File(path)) { at, key -> readOnly(at, key) { it.version.toLong() } }
    val right = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 1 })
    val wrong = DatabaseKey(ByteArray(DatabaseKey.SIZE) { 2 })
    try {
        encryptedDriver(context, path, right).use { driver ->
            driver.execute(null, "INSERT INTO setting(key, value) VALUES ('$MARK', '$MARK')", 0)
            val pragmas =
                listOf("foreign_keys", "synchronous", "journal_mode", "auto_vacuum").map { driver.first("PRAGMA $it") }
            if (pragmas != listOf("1", "2", "wal", "2")) return "the connection has $pragmas"
            givesNothingBack(driver)?.let {
                return it
            }
        }
        if (folder.listFiles().orEmpty().any { MARK in it.readBytes().decodeToString() })
            return "a text is there in the clear"
        val header = onDisk().header()
        if (header != DatabaseHeader.ENCRYPTED) return "the header is $header"

        encryptedDriver(context, path, right).use { driver ->
            if (driver.first("SELECT value FROM setting WHERE key = '$MARK'") != MARK)
                return "the row is not there after a reopen"
        }
        if (onDisk().version(right) !is StoredVersion.Found) return "the right key is refused"
        if (onDisk().version(wrong) != StoredVersion.Unreadable) return "a wrong key is not refused"

        val opened = runCatching { encryptedDriver(context, path, wrong).use { it.first("PRAGMA user_version") } }
        if (opened.isSuccess) return "the driver opens with a wrong key"
        val error = generateSequence(opened.exceptionOrNull()) { it.cause }.joinToString { it.toString() }
        if ("0202" in error) return "the key is in the error"
        if (onDisk().version(right) !is StoredVersion.Found) return "a wrong key has harmed the file"
        findsATornPage(context, File(path), right)?.let {
            return it
        }
        return null
    } finally {
        folder.deleteRecursively()
    }
}

/**
 * The pragma that gives pages back is no query and no change to Android's classes, so only a phone or an emulator can
 * say that it works.
 */
private fun givesNothingBack(driver: SqlDriver): String? {
    fun bytes() = driver.first("PRAGMA page_count")?.toLong() ?: 0
    driver.execute(null, "INSERT INTO setting(key, value) VALUES ('big', hex(zeroblob(2000000)))", 0)
    val full = bytes()
    driver.execute(null, "DELETE FROM setting WHERE key = 'big'", 0)
    val done = finish { DefaultStorageDao(AppDatabase(driver), driver, dispatchers).giveBack() }
    val free = driver.first("PRAGMA freelist_count")
    return if (done?.isSuccess == true && free == "0" && bytes() < full / 2) null
    else "no space given back: $done, $free free, $full -> ${bytes()} pages"
}

/** The check of the whole file, over SQLCipher as the app has it: one changed byte in the last page. */
private fun findsATornPage(context: Context, file: File, key: DatabaseKey): String? {
    val whole = finish { fileCheck(file.path, key, dispatchers).read() }?.getOrThrow()
    if (whole != FileCondition.Whole) return "a file that is fine is $whole"
    val bytes = file.readBytes()
    bytes[bytes.size - 2_000]++
    file.writeBytes(bytes)
    val torn = finish { fileCheck(file.path, key, dispatchers).read() }?.getOrThrow()
    if (torn != FileCondition.Damaged) return "a file with a torn page is $torn"
    // The same page met by the app's own connection: the statement fails, and nothing deletes or repairs the file.
    val asked = runCatching {
        encryptedDriver(context, file.path, key).use { driver ->
            driver.first("PRAGMA quick_check(1)").also { driver.first("SELECT sum(length(value)) FROM setting") }
        }
    }
    if (asked.getOrNull() == "ok") return "the driver finds a torn page right"
    if (!file.exists()) return "the driver has deleted a damaged file"
    return if (file.readBytes().contentEquals(bytes)) null else "a damaged file was changed"
}

private val dispatchers = AppDispatchers(io = Dispatchers.Default)

/** Null: not within 20 s. */
private fun <T> finish(work: suspend () -> T): Result<T>? {
    var done: Result<T>? = null
    val over = CountDownLatch(1)
    work.startCoroutine(
        Continuation(EmptyCoroutineContext) {
            done = it
            over.countDown()
        },
    )
    over.await(20, TimeUnit.SECONDS)
    return done
}

private inline fun <T> SqlDriver.use(block: (SqlDriver) -> T): T =
    try {
        block(this)
    } finally {
        close()
    }

private fun SqlDriver.first(sql: String): String? =
    executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

private const val MARK = "MARK-IN-THE-CLEAR"
