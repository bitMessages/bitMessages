package com.yet1other.bit.database.driver

import android.content.Context
import android.os.CancellationSignal
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.failure.databaseCode
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.database.health.PAGE_CHECK
import com.yet1other.bit.database.health.QUICK_CHECK
import com.yet1other.bit.database.health.conditionOf
import com.yet1other.bit.database.health.conditionOfError
import com.yet1other.bit.database.health.stoppable

/** The check of `app.db`, with the [key] that opens it. */
fun androidDatabaseCheck(context: Context, key: DatabaseKey, dispatchers: AppDispatchers): DatabaseCheck =
    fileCheck(context.getDatabasePath(DATABASE_NAME).path, key, dispatchers)

internal fun fileCheck(path: String, key: DatabaseKey, dispatchers: AppDispatchers) = DatabaseCheck {
    val signal = CancellationSignal()
    stoppable(dispatchers.io, stop = signal::cancel) { readAll(path, key, signal) }
}

private fun readAll(path: String, key: DatabaseKey, signal: CancellationSignal): FileCondition =
    try {
        readOnly(path, key) { database ->
            val answer =
                database.rawQueryWithFactory(null, QUICK_CHECK, null as Array<String>?, "", signal).use {
                    it.firstText()
                }
            conditionOf(answer) {
                database.rawQuery(PAGE_CHECK, null as Array<String>?).use { rows ->
                    buildList { while (rows.moveToNext()) add(rows.getString(0)) }
                }
            }
        }
    } catch (e: IllegalStateException) {
        // A build without the cipher: a mistake of ours, not a state of the file.
        throw e
    } catch (e: Exception) {
        conditionOfError(e.databaseCode())
    }
