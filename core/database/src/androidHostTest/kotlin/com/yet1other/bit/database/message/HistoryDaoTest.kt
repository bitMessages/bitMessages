package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.database.message.model.NewIncoming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class HistoryDaoTest {

    /** Keeps the text of each statement, to ask SQLite for its plan. */
    private class Noting(private val driver: SqlDriver) : SqlDriver by driver {
        val asked = mutableListOf<String>()

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (app.cash.sqldelight.db.SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            asked += sql
            return driver.executeQuery(identifier, sql, mapper, parameters, binders)
        }
    }

    private val driver =
        Noting(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
                AppDatabase.Schema.synchronous().create(it)
            },
        )
    private val peer = ByteArray(8) { 7 }

    private fun TestScope.daos() =
        DatabaseDaos.create(AppDatabase(driver), AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    private fun id(n: Int) = ByteArray(16).also { it[15] = n.toByte() }

    /** Two times, and in each two numbers, and in each two ids: every part of the order decides once. */
    @Test
    fun placesFollowTheDisplayOrderAlsoWithinOneTimeAndOneNumber() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        val elsewhere = daos.chats.ensurePrivateChat(ByteArray(8) { 8 }, 1)
        val rows =
            listOf(10L to 1L, 10L to 2L, 20L to 1L, 20L to 2L).flatMap { (at, seq) -> listOf(at to seq, at to seq) }
        rows.indices.reversed().forEach { i ->
            val (at, seq) = rows[i]
            // Ids above 127, where a signed comparison would turn the order round.
            daos.messages.insertIncoming(NewIncoming(id(120 + i * 2), chat, peer, seq, at, at, "$i", 0)) { at }
            daos.messages.insertIncoming(
                NewIncoming(id(1 + i), elsewhere, ByteArray(8) { 8 }, seq, at, at, "not here", 0),
            ) {
                at
            }
        }
        val places = rows.indices.map { daos.history.placeOf(chat, id(120 + it * 2))!! }
        fun List<MessagePlace>.ids() = map { it.messageId.toHex() }

        assertEquals(places.ids(), daos.history.after(chat, MessagePlace.FIRST, 99).ids())
        assertEquals(places.reversed().ids(), daos.history.before(chat, MessagePlace.LAST, 99).ids())
        for ((i, place) in places.withIndex()) {
            assertEquals(places.drop(i + 1).ids(), daos.history.after(chat, place, 99).ids(), "after $i")
            assertEquals(places.take(i).reversed().ids(), daos.history.before(chat, place, 99).ids(), "before $i")
            assertEquals(places.size - i - 1L, daos.history.unreadAfter(chat, place), "unread after $i")
            assertEquals(
                places.drop(i + 1).map { it.messageId.toHex() },
                daos.history.textsAfter(chat, place, 99).map { it.message_id.toHex() },
            )
            for (j in i until places.size) {
                assertEquals(
                    (i..j).map { "$it" },
                    daos.history.between(chat, place, places[j]).map { it.body },
                    "$i..$j",
                )
            }
        }
        assertEquals(places.first().messageId.toHex(), daos.history.firstUnread(chat)!!.messageId.toHex())
    }

    /**
     * No query of a window reads all of a table or puts a whole chat in order: only messages of one time are sorted.
     */
    @Test
    fun everyQueryOfAWindowGoesOverAnIndex() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        (1..50).forEach {
            daos.messages.insertIncoming(NewIncoming(id(it), chat, peer, it.toLong(), 1, 1, "$it", 0)) { _ ->
                it.toLong()
            }
        }
        val place = daos.history.placeOf(chat, id(25))!!
        driver.asked.clear()

        daos.history.before(chat, place, 3)
        daos.history.after(chat, place, 3)
        daos.history.between(chat, place, place)
        daos.history.reactions(chat, place, place)
        daos.history.firstUnread(chat)
        daos.history.unreadAfter(chat, place)
        daos.history.textsAfter(chat, place, 3)
        daos.history.content(chat).first()
        daos.chats.chatSummaries().first()
        val queries = driver.asked.toList()

        assertEquals(9, queries.size)
        for (sql in queries) {
            val plan = plan(sql)
            // The rows of Home are read whole: one for a chat, not for a message.
            assertTrue(plan.none { "SCAN" in it && !it.startsWith("SCAN c") }, "$plan\n$sql")
            if ("FROM chat c" !in sql) {
                assertTrue(plan.none { "TEMP B-TREE FOR ORDER BY" in it && "reaction" !in sql }, "$plan\n$sql")
            }
        }
        assertTrue(plan(queries.first { "unread = 1" in it }).any { "private_message_unread" in it })
    }

    private fun plan(sql: String): List<String> =
        driver
            .executeQuery(
                null,
                "EXPLAIN QUERY PLAN $sql",
                { cursor ->
                    val steps = mutableListOf<String>()
                    while (cursor.next().value) steps += cursor.getString(3).orEmpty()
                    QueryResult.Value(steps.toList())
                },
                0,
                null,
            )
            .value
}
