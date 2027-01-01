package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A file of every committed version, upgraded with foreign keys on, as the app's drivers do. */
class SchemaUpgradeTest {

    private val schema = AppDatabase.Schema.synchronous()
    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val url = "jdbc:sqlite:${file.path}"

    @AfterTest
    fun tearDown() {
        file.delete()
    }

    private fun SqlDriver.rows(sql: String): List<String?> =
        executeQuery(
                null,
                sql,
                { cursor -> QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0)) }) },
                0,
            )
            .value

    /** What SQLite keeps of each table and index, without the comments and spaces of its text. */
    private fun SqlDriver.parts(): List<String?> =
        rows(
            "SELECT m.type || ' ' || m.name || ' ' || coalesce((SELECT group_concat(name || ' ' || type || ' ' || " +
                "\"notnull\" || ' ' || coalesce(dflt_value, '') || ' ' || pk) FROM pragma_table_info(m.name)), '') || " +
                "coalesce((SELECT group_concat(name) FROM pragma_index_info(m.name)), '') " +
                "FROM sqlite_master m WHERE m.name NOT LIKE 'sqlite_%' ORDER BY 1",
        )

    @Test
    fun anUpgradedFileHasTheSchemaOfANewOneAndEveryRow() {
        val expected =
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties()).use {
                schema.create(it)
                it.parts()
            }
        for (version in 1 until schema.version) {
            File("src/commonMain/sqldelight/databases/$version.db").copyTo(file, overwrite = true)
            JdbcSqliteDriver(url, foreignKeysOn()).use { db ->
                listOf(
                        "INSERT INTO peer(peer_id, nickname, last_seen) VALUES (zeroblob(8), 'Alex', 2)",
                        "INSERT INTO chat(chat_id, kind, peer_id, last_activity) VALUES (1, 'PRIVATE', zeroblob(8), 30)",
                        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) " +
                            "VALUES (X'B1', 1, zeroblob(8), 1, 30, 30, 'theirs', 'RECEIVED')",
                    )
                    .forEach { db.execute(null, it, 0) }
                schema.migrate(db, version, schema.version)

                assertEquals(expected, db.parts(), "from $version")
                assertEquals(listOf<String?>("theirs"), db.rows("SELECT body FROM private_message"))
                assertEquals(listOf<String?>("Alex"), db.rows("SELECT nickname FROM peer"))
                assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
            }
        }
    }
}
