package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import co.touchlab.sqliter.sqlite3.sqlite3_progress_handler
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.database.health.PAGE_CHECK
import com.yet1other.bit.database.health.QUICK_CHECK
import com.yet1other.bit.database.health.conditionOf
import com.yet1other.bit.database.health.conditionOfError
import com.yet1other.bit.database.health.stoppable
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction

/** The check of `app.db`, with the [key] that opens it. */
fun nativeDatabaseCheck(key: DatabaseKey, dispatchers: AppDispatchers): DatabaseCheck =
    fileCheck(nativeDatabasePath(), key, dispatchers)

@OptIn(ExperimentalAtomicApi::class)
internal fun fileCheck(path: String, key: DatabaseKey, dispatchers: AppDispatchers) = DatabaseCheck {
    val isStopped = AtomicBoolean(false)
    stoppable(dispatchers.io, stop = { isStopped.store(true) }) { readAll(path, key, isStopped) }
}

@OptIn(ExperimentalAtomicApi::class, ExperimentalForeignApi::class)
internal fun readAll(path: String, key: DatabaseKey, isStopped: AtomicBoolean): FileCondition =
    try {
        readOnly(path, key) { db ->
            untilStopped(db, isStopped) {
                conditionOf(rows(db, QUICK_CHECK).firstOrNull()?.single()) { rows(db, PAGE_CHECK).map { it.single() } }
            }
        }
    } catch (e: SqliteRefused) {
        conditionOfError(e.code)
    }

/**
 * SQLite asks [isStopped] on its way. Not `sqlite3_interrupt`: from another thread it could meet a connection that is
 * closed already.
 */
@OptIn(ExperimentalAtomicApi::class, ExperimentalForeignApi::class)
private fun <T> untilStopped(db: CPointer<sqlite3>, isStopped: AtomicBoolean, read: () -> T): T {
    val flag = StableRef.create(isStopped)
    try {
        sqlite3_progress_handler(
            db,
            STEPS,
            staticCFunction { it -> if (it!!.asStableRef<AtomicBoolean>().get().load()) 1 else 0 },
            flag.asCPointer(),
        )
        return read()
    } finally {
        sqlite3_progress_handler(db, 0, null, null)
        flag.dispose()
    }
}

/** Of SQLite's own count, between two questions. */
private const val STEPS = 1_000
