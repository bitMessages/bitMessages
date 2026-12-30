package com.yet1other.bit.messaging.sim

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/**
 * A database that refuses the statements [fails] picks, as a full disk does. Before the statement runs, so the real
 * driver rolls back.
 */
internal class FailingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
    var fails: (sql: String) -> Boolean = { false }

    /** Every change to a table fails; reads go on, as with a full disk. */
    fun full() {
        fails = { sql -> WRITE.containsMatchIn(sql) }
    }

    /** As [full], but a text can still be sent: that it was tried is stored first (`outgoingForSend`). */
    fun fullAfterTheSend() {
        fails = { sql -> WRITE.containsMatchIn(sql) && "SET attempts = 1" !in sql }
    }

    fun works() {
        fails = { false }
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        check(sql)
        return delegate.execute(identifier, sql, parameters, binders)
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        check(sql)
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    private fun check(sql: String) {
        if (fails(sql)) throw Exception("[SQLITE_FULL] database or disk is full")
    }

    private companion object {
        val WRITE = Regex("^\\s*(INSERT|UPDATE|DELETE|REPLACE)", RegexOption.IGNORE_CASE)
    }
}
