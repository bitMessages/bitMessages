package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/**
 * 5,000 messages: a first window, and one tick read again, beside the whole chat as it was read before. The times are
 * printed, not checked.
 */
class HistoryMeasureTest {

    @Test
    fun aWindowOfALongChat() =
        runTest(timeout = 2.minutes) {
            withContext(Dispatchers.Default) {
                val dispatchers = AppDispatchers()
                val daos =
                    DatabaseDaos.create(
                        AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                        dispatchers,
                    )
                val peer = ByteArray(8) { 7 }
                val chat = daos.chats.ensurePrivateChat(peer, 1)
                fun id(n: Int) =
                    ByteArray(16).also {
                        it[14] = (n shr 8).toByte()
                        it[15] = n.toByte()
                    }
                for (n in 1..MESSAGES) {
                    daos.messages.insertOutgoing(
                        NewOutgoing(
                            id(n),
                            chat,
                            peer,
                            "message $n of a long chat",
                            n.toLong(),
                            9_999,
                            MessageStatus.SENDING,
                        ),
                    )
                }
                suspend fun window(start: HistoryPlace) =
                    WindowedChatHistory(start, dispatchers) {
                            PrivateRows(
                                ChatId(chat),
                                daos.history,
                                daos.events,
                                FakeSettingsRepository(),
                                space(),
                                MutableStateFlow(emptySet()),
                            )
                        }
                        .window
                        .first()

                val all = median {
                    assertEquals(MESSAGES, daos.history.between(chat, MessagePlace.FIRST, MessagePlace.LAST).size)
                }
                val newest = median { assertEquals(60, window(HistoryPlace.Newest).entries.size) }
                val middle = median {
                    assertEquals(
                        121,
                        window(HistoryPlace.Message(daos.history.placeOf(chat, id(2_500))!!.key)).entries.size,
                    )
                }
                println("HistoryMeasure: whole chat $all, window at the end $newest, window in the middle $middle")
            }
        }

    private suspend fun median(call: suspend () -> Unit): Duration = List(21) { measureTime { call() } }.sorted()[10]

    private companion object {
        const val MESSAGES = 5_000
    }
}
