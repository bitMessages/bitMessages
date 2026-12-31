package com.yet1other.bit.wipe

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.AppLauncher
import com.yet1other.bit.AppStart
import com.yet1other.bit.audio.di.AndroidAudioBindings
import com.yet1other.bit.background.ScreenPresence
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.data.storage.openDatabase
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DatabaseFile
import com.yet1other.bit.database.driver.DatabaseHeader
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.driver.StoredVersion
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.database.saved.SavedToKeep
import com.yet1other.bit.database.saved.savedToKeep
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.HostAudio
import com.yet1other.bit.di.HostPhotos
import com.yet1other.bit.di.MemoryFileDisk
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatPlace
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.device.AppPresence
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.settings.model.AppVersion
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import com.yet1other.bit.feature.chat.di.AndroidChatBindings
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.tab.settings.AppLanguage
import com.yet1other.bit.feature.tab.settings.page.network.BackgroundWork
import com.yet1other.bit.media.di.AndroidFileBindings
import com.yet1other.bit.media.di.AndroidMediaBindings
import com.yet1other.bit.media.di.MediaBindings
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import com.yet1other.bit.vault.DatabaseKeyState
import com.yet1other.bit.vault.DatabaseKeyStore
import com.yet1other.bit.vault.DefaultGroupKeyStore
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.ErasableSecretStore
import com.yet1other.bit.vault.KeyNotErased
import com.yet1other.bit.vault.KeyVaultResult
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.SecureRandom
import java.sql.DriverManager
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The emergency wipe end to end on the host: a real graph over a database file and a secret store, an identity and a
 * changed setting, then the app's wipe steps, then a new graph over the same file path and store, as iOS builds after a
 * wipe and Android after its restart. Nothing of the first identity may be left, and the first graph, still in memory
 * as on iOS, cannot reach the new database file (review of PR 13, finding 1).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WipeStepsTest {

    private val dir: File = Files.createTempDirectory("wipe-app").toFile()
    private val database = File(dir, "app.db")
    private val secrets = MapSecretStore()
    private val kept = MapSecretStore()

    /** What the key store keeps on the disk; each process has its own [ProcessKeys] over it. */
    private val keyOnDisk = KeyOnDisk()
    private var keys = ProcessKeys(keyOnDisk)
    private var keyCalls = StoreCalls()

    /**
     * What `app.db` was encrypted with. The host has no SQLCipher, so [file] says what the real one would say of the
     * key.
     */
    private var encryptedWith: ByteArray? = null
    private var plaintext = false
    private val file =
        object : DatabaseFile {
            override fun header() =
                when {
                    !database.exists() -> DatabaseHeader.MISSING
                    plaintext -> DatabaseHeader.PLAINTEXT
                    else -> DatabaseHeader.ENCRYPTED
                }

            /** [key] does not show its bytes: it is the one that [keys] gave last. */
            override fun version(key: DatabaseKey) =
                if (!plaintext && keys.given.contentEquals(encryptedWith))
                    StoredVersion.Found(AppDatabase.Schema.version)
                else StoredVersion.Unreadable
        }
    private val databases = DatabaseSwitch()
    private val marker = MemoryMarker()
    private val fileDisk = MemoryFileDisk()

    /** Trouble while a wipe reads the old database, and while it deletes: what a test makes of them. */
    private var onRead: () -> Unit = {}
    private var onDelete: () -> Unit = {}
    private var onFiles: () -> Unit = {}
    private var onStop: () -> Unit = {}
    private var onTraces: () -> Unit = {}
    private var filesErased = 0
    private var tracesCleared = 0
    private val keep = keep(kept)

    @AfterTest
    fun tearDown() {
        // A graph's repository scopes outlive the test: a settings write notifies their flows, which query again
        // on Dispatchers.Default. Cut them off as a wipe does before the files go, or a late query fails to open
        // the deleted file and the next test fails on that leaked exception.
        databases.seal()
        runBlocking { databases.awaitIdle() }
        dir.deleteRecursively()
    }

    @Test
    fun after_the_wipe_the_database_the_settings_and_the_identity_entry_are_gone() = runTest {
        val before = graph()
        before.identityRepository.state.first { it != IdentityState.Loading }
        before.identityRepository.prepare()
        assertEquals(true, before.identityRepository.finish("Alex", avatar = null))
        before.identityRepository.state.filter { it is IdentityState.Ready }.first()
        before.settingsRepository.setTheme(ThemeMode.Dark)
        assertIs<KeyVaultResult.Present<*>>(DefaultKeyVault(secrets).identity())

        // A wipe that a kill interrupted after the marker: the launch resume runs every step (a hold runs the same).
        val wipe = wipe(keep)
        assertEquals(true, wipe.resumeIfMarked())
        assertEquals(WipeState.Idle, wipe.state.value)

        listOf("", "-wal", "-shm", "-journal").forEach { assertFalse(File(database.path + it).exists(), "app.db$it") }
        // The vault's own reader sees no identity: the entry name here and in DefaultKeyVault still match.
        assertEquals(KeyVaultResult.Absent, DefaultKeyVault(secrets).identity())

        databases.next()
        val after = graph()
        assertEquals(
            IdentityState.NeedsOnboarding,
            after.identityRepository.state.first { it != IdentityState.Loading },
        )
        assertEquals(ThemeMode.System, after.settingsRepository.theme.first())

        // The old graph writes again, as its runtime or a repository scope could after the reset: it is cut off.
        assertFailsWith<CancellationException> { before.settingsRepository.setTheme(ThemeMode.Light) }
        assertEquals(ThemeMode.System, after.settingsRepository.theme.first())
    }

    /**
     * ADR-006 §5: a kill between the two leaves a database that nobody can read, never the readable one of an identity
     * that is gone.
     */
    @Test
    fun the_key_of_the_database_goes_before_the_identity() = runTest {
        keys.make()
        secrets.put("identity", "keys")
        var keyAtIdentity: ByteArray? = byteArrayOf(1)
        val store =
            object : ErasableSecretStore by secrets {
                override suspend fun erase() {
                    keyAtIdentity = keyOnDisk.key
                    secrets.erase()
                }
            }

        steps(store = store).eraseKeys()

        assertNull(keyAtIdentity, "the key was still there when the identity went")
        assertEquals(emptySet(), secrets.filled())
    }

    @Test
    fun no_key_of_a_group_is_left_and_the_notes_that_were_kept_stay_readable() = runTest {
        val before = graph()
        before.identityRepository.state.first { it != IdentityState.Loading }
        before.identityRepository.prepare()
        assertEquals(true, before.identityRepository.finish("Sam", avatar = null))
        before.identityRepository.state.filter { it is IdentityState.Ready }.first()
        assertIs<CreateGroupResult.Created>(before.groups.create("Camp B", null, emptySet()))
        assertIs<CreateGroupResult.Created>(before.groups.create("Kitchen", null, emptySet()))
        assertEquals(2, DefaultGroupKeyStore(secrets).epochs().size)
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertEquals(emptySet(), secrets.filled(), "the identity and the keys of the groups")
        assertEquals(setOf(SavedKeep.ENTRY), kept.filled())
        assertRestored("Gate code 4417")
        assertEquals(emptySet(), kept.filled())
    }

    /**
     * The chat is open under the wipe, with a text that is not stored yet, and closes only after it, as on iOS. The
     * main thread is a real one: the database answers on others.
     */
    @Test
    fun the_draft_and_the_place_are_gone_and_an_open_chat_does_not_write_them_back() = runTest {
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(main)
        try {
            val before = graph()
            before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
            val chat = before.savedMessages.chat()
            val place = ChatPlace(saved(before).first().single().key, offset = 12)
            val lifecycle = LifecycleRegistry()
            val open =
                withContext(main) {
                    before.chatComponent(DefaultComponentContext(lifecycle), chat) {}.also { lifecycle.resume() }
                }
            eventually { withContext(main) { open.model.value.place != null } }
            withContext(main) {
                open.onListPlaced(open.model.value.place!!.move)
                open.onTextChanged("Meet at the", edited = null)
                lifecycle.pause()
            }
            // One after the other: this driver has a connection per thread, and refuses two writers at once
            // (SQLITE_BUSY).
            eventually { before.chatDrafts.draft(chat)?.text == "Meet at the" }
            withContext(main) {
                lifecycle.resume()
                open.onListStands(place.message.value, place.offset)
                lifecycle.pause()
            }
            eventually { before.chatDrafts.place(chat) == place }
            withContext(main) {
                lifecycle.resume()
                open.onTextChanged("Meet at the tent", edited = null)
            }

            assertEquals(true, wipe(keep).resumeIfMarked())
            databases.next()
            val after = graph()
            assertEquals(chat, after.savedMessages.chat(), "the same number, so a late write would find a chat")

            withContext(main) { lifecycle.destroy() }
            // Longer than the pause in the typing.
            withContext(Dispatchers.Default) { delay(800) }
            assertFailsWith<CancellationException> { before.chatDrafts.setPlace(chat, place) }
            assertEquals(null, after.chatDrafts.draft(chat))
            assertEquals(null, after.chatDrafts.place(chat))
            assertEquals(emptyMap(), after.chatDrafts.drafts.first())
        } finally {
            Dispatchers.resetMain()
            main.close()
        }
    }

    /** A file of a chat and a readable copy of it, over [graph]'s store. */
    private suspend fun keptFile(graph: WipeTestGraph): StoredFile {
        // Makes the database.
        graph.savedMessages.chat()
        fileDisk.contents["/tmp/route.pdf"] = ByteArray(20_000) { it.toByte() }
        val file = graph.fileStore.keep("/tmp/route.pdf", maxBytes = 1_000_000)!!.file
        graph.fileStore.copy(file, "route.pdf")!!
        assertEquals(1, fileDisk.list(fileDisk.files).size)
        assertEquals(1, fileDisk.list(fileDisk.copies).size)
        return file
    }

    private fun assertFilesGone() {
        assertEquals(emptyList(), fileDisk.list(fileDisk.files) + fileDisk.list(fileDisk.copies))
    }

    @Test
    fun the_files_go_before_the_database_and_the_wiped_graph_makes_no_more() = runTest {
        val graph = graph()
        val file = keptFile(graph)
        val waiting = graph.fileStore.reserve(9_000)
        val writer = graph.fileStore.write(waiting)!!
        val databaseWasThere = mutableListOf<Boolean>()
        fileDisk.onDelete = { databaseWasThere += database.exists() }

        val files = FileSwitch(fileDisk).also { it.attach(graph.fileStore) }
        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep, files).resumeIfMarked() })

        assertEquals(listOf(true, true), databaseWasThere, "the files and the copies, both before the database")
        assertFalse(database.exists())
        // A transfer that runs on in the old graph, as on iOS.
        assertEquals(false, writer.append(ByteArray(9_000)))
        assertEquals(null, graph.fileStore.keep("/tmp/route.pdf", maxBytes = 1_000_000))
        assertEquals(null, graph.fileStore.copy(file, "route.pdf"))
        assertFilesGone()
    }

    @Test
    fun killed_after_the_marker_the_resumed_wipe_deletes_the_files_without_a_graph() = runTest {
        keptFile(graph())

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertFilesGone()
        assertFalse(database.exists())
    }

    @Test
    fun killed_between_the_files_and_the_database_the_resumed_wipe_finishes_and_the_kept_notes_come_back() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        keptFile(before)
        FileSwitch(fileDisk).wipe()
        assertFilesGone()
        assertTrue(database.exists())

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertFalse(database.exists())
        assertRestored("Gate code 4417")
    }

    @Test
    fun a_file_that_cannot_be_deleted_fails_the_wipe_but_its_key_goes_with_the_database() = runTest {
        keptFile(graph())
        fileDisk.onDelete = { if (it == fileDisk.files) error("not deleted") }

        val wipe = wipe(keep)
        assertEquals(false, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        assertEquals(WipeState.Failed(WipeStep.Database), wipe.state.value)
        assertTrue(marker.exists())
        assertFalse(database.exists())
        assertEquals(1, fileDisk.list(fileDisk.files).size)

        fileDisk.onDelete = {}
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        assertFilesGone()
        assertFalse(marker.exists())
    }

    private suspend fun eventually(check: suspend () -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (!check()) delay(10) } }

    @Test
    fun with_the_switch_off_saved_messages_come_back_after_the_wipe_and_the_switch_stays_off() = runTest {
        val before = graph()
        assertEquals(
            true,
            before.savedMessages.save(
                listOf(SavedItem("Gate code 4417", from = null), SavedItem("Meet at the tent", from = "3F2A")),
            ),
        )
        before.savedMessages.setEraseOnWipe(false)

        val wipe = wipe(keep)
        // In real time: the copy's time limit must not run on the test's virtual clock while the database answers.
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        listOf("", "-wal", "-shm", "-journal").forEach { assertFalse(File(database.path + it).exists(), "app.db$it") }

        databases.next()
        val after = graph()
        keep.attach(after.savedRestore)
        val restored = saved(after).first { it.size == 2 }
        assertEquals(listOf("Gate code 4417", "Meet at the tent"), restored.map { it.text })
        assertEquals(listOf(null, "3F2A"), restored.map { it.forwardedFrom })
        assertEquals(false, after.savedMessages.eraseOnWipe.first { !it })
        // The copy is put back once: the store is erased last.
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (kept.get(SavedKeep.ENTRY) != null) delay(10) } }
    }

    @Test
    fun with_the_switch_on_nothing_of_saved_messages_is_kept() = runTest {
        val before = graph()
        assertEquals(true, before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null))))

        val wipe = wipe(keep)
        // In real time: the copy's time limit must not run on the test's virtual clock while the database answers.
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })

        assertNull(kept.get(SavedKeep.ENTRY))
        databases.next()
        val after = graph()
        keep.attach(after.savedRestore)
        assertEquals(emptyList(), savedTexts(after))
        assertEquals(true, after.savedMessages.eraseOnWipe.first())
    }

    @Test
    fun a_kept_copy_that_cannot_be_cleared_fails_the_wipe_and_a_retry_with_a_working_store_empties_it() = runTest {
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val store = TroubledStore(kept).also { it.refuse = { true } }
        val keep = keep(store)
        // Makes the file.
        graph().savedMessages.chat()
        val wipe = wipe(keep)
        // The start of this wipe could not clear it either.
        marker.write(earlierLeft = true)

        assertEquals(false, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        assertEquals(WipeState.Failed(WipeStep.StopRuntime), wipe.state.value)
        assertEquals(true, marker.exists())
        assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY))
        assertEquals(false, database.exists(), "the steps after the failed one ran")

        store.refuse = { false }
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        assertEquals(WipeState.Idle, wipe.state.value)
        assertNull(kept.get(SavedKeep.ENTRY))
    }

    @Test
    fun the_old_copy_is_not_put_back_while_a_wipe_is_unfinished() = runTest {
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        marker.write()
        val graph = graph()

        keep.attach(graph.savedRestore)

        withContext(Dispatchers.Default) { delay(300) }
        assertEquals(emptyList(), savedTexts(graph))
        assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY))
    }

    @Test
    fun with_the_switch_on_an_old_copy_is_not_restored() = runTest {
        val before = graph()
        assertEquals(true, before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null))))
        kept.put(SavedKeep.ENTRY, OLD_COPY)

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertNothingRestored()
    }

    @Test
    fun killed_after_the_marker_the_resumed_wipe_keeps_the_notes_with_the_switch_off() = runTest {
        val before = graph()
        before.savedMessages.save(
            listOf(SavedItem("Gate code 4417", from = null), SavedItem("Meet at the tent", from = "3F2A")),
        )
        before.savedMessages.setEraseOnWipe(false)

        // The next process: no graph was ever attached to the wipe.
        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertRestored("Gate code 4417", "Meet at the tent")
    }

    /**
     * Texts and a voice note in Saved with the switch off: only the texts may come back (ADR-052 amendment 1, rules 6
     * and 7).
     */
    private suspend fun savedWithAVoiceNote(graph: WipeTestGraph) {
        graph.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        val chat = graph.savedMessages.chat()
        assertEquals(
            SendResult.Committed,
            graph.chatRepository.sendVoice(chat, EncodedVoice(byteArrayOf(2, 1, 2), 1_000, listOf(9))),
        )
        graph.savedMessages.save(listOf(SavedItem("Meet at the tent", from = "3F2A")))
        graph.savedMessages.setEraseOnWipe(false)
        assertEquals(3, savedTexts(graph).size)
    }

    @Test
    fun by_the_hold_with_the_switch_off_the_texts_come_back_and_the_voice_note_does_not() = runTest {
        savedWithAVoiceNote(graph())
        val finished = CompletableDeferred<Unit>()
        val service =
            DefaultWipeService(
                marker,
                steps(keep(kept)),
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SystemClocks.monotonic,
            ) {
                finished.complete(Unit)
            }

        service.holdStarted()
        // In real time: the hold's 3 s and the copy's time limit.
        withContext(Dispatchers.Default) { withTimeout(15_000) { finished.await() } }

        assertFalse(database.exists())
        assertRestored("Gate code 4417", "Meet at the tent")
        assertVoiceGone()
    }

    @Test
    fun killed_after_the_marker_the_resumed_wipe_keeps_the_texts_and_not_the_voice_note() = runTest {
        savedWithAVoiceNote(graph())

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertRestored("Gate code 4417", "Meet at the tent")
        assertVoiceGone()
    }

    /** After [assertRestored]: the new database has no voice row, and nothing in the copy of the store can make one. */
    private fun assertVoiceGone() {
        JdbcSqliteDriver("jdbc:sqlite:${database.path}", Properties()).use { db ->
            val count =
                db.executeQuery(
                        null,
                        "SELECT count(*) FROM saved_voice",
                        { c ->
                            c.next()
                            app.cash.sqldelight.db.QueryResult.Value(c.getLong(0))
                        },
                        0,
                    )
                    .value
            assertEquals(0L, count)
        }
    }

    @Test
    fun killed_after_the_marker_the_resumed_wipe_erases_the_notes_with_the_switch_on() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertNothingRestored()
    }

    @Test
    fun killed_after_the_database_was_deleted_the_resumed_wipe_leaves_the_copy() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        onFiles = { error("killed") }
        assertEquals(false, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })
        assertFalse(database.exists())

        onFiles = {}
        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertRestored("Gate code 4417")
    }

    @Test
    fun a_resumed_wipe_that_fails_opens_only_C11_and_its_retry_leads_to_a_start_with_the_kept_notes() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        marker.write()
        onFiles = { error("a folder that cannot be emptied") }
        val finished = CompletableDeferred<Unit>()
        val service =
            DefaultWipeService(marker, steps(), backgroundScope, MonotonicClock { testScheduler.currentTime }) {
                finished.complete(Unit)
            }
        // As the apps: the graph and its copy of Saved messages hang off the launch.
        val start = launch(service)

        assertEquals(WipeState.Failed(WipeStep.Files), service.state.value)
        assertIs<AppStart.WipeUnfinished>(start)
        assertFalse(database.exists(), "no graph made a new database")

        onFiles = {}
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            start.wipe(DefaultComponentContext(LifecycleRegistry())) {}.onHoldStarted()
            finished.await()
        } finally {
            Dispatchers.resetMain()
        }
        assertFalse(marker.exists())

        // The restarted process: a switch and a service of its own.
        databases.next()
        assertIs<AppStart.Ready>(
            launch(
                DefaultWipeService(marker, steps(), backgroundScope, MonotonicClock { testScheduler.currentTime }) {},
            ),
        )
        assertRestored("Gate code 4417")
    }

    @Test
    fun only_the_launch_that_finished_the_wipe_refuses_the_state_the_system_saved_before_it() = runTest {
        marker.write()

        val resumed =
            launch(
                DefaultWipeService(marker, steps(), backgroundScope, MonotonicClock { testScheduler.currentTime }) {},
            )
        assertFalse(marker.exists())
        assertFalse(assertIs<AppStart.Ready>(resumed).launch.restoresState)

        databases.next()
        val normal =
            launch(
                DefaultWipeService(marker, steps(), backgroundScope, MonotonicClock { testScheduler.currentTime }) {},
            )
        assertTrue(assertIs<AppStart.Ready>(normal).launch.restoresState)
    }

    private suspend fun launch(service: DefaultWipeService): AppStart = launcher(service).answered()

    private fun launcher(service: DefaultWipeService) =
        AppLauncher(
            service,
            RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default)),
            databases,
            keyCalls,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
            open = { openDatabase(file, keys) },
            databaseExists = database::exists,
            check = { DatabaseCheck { FileCondition.Whole } },
            stopApp = {},
            createGraph = { graph().also { it.savedRestore } },
        )

    @Test
    fun killed_between_the_database_and_its_side_files_the_resumed_wipe_removes_them_and_leaves_the_copy() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        onDelete = {
            File(database.path + "-wal").writeText("left behind")
            error("killed")
        }
        assertEquals(false, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        onDelete = {}
        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertFalse(File(database.path + "-wal").exists())
        assertRestored("Gate code 4417")
    }

    @Test
    fun a_database_that_nobody_can_read_goes_and_a_copy_that_is_there_is_left_alone() = runTest {
        val unreadable =
            listOf<Pair<String, suspend () -> Unit>>(
                "another key" to { encryptedWith = ByteArray(DatabaseKey.SIZE) },
                "plaintext" to { plaintext = true },
                "a damaged key" to { keys.damaged = true },
                "no key" to { keys.erase() },
            )
        onRead = { error("nothing to read") }
        for ((what, make) in unreadable) {
            encryptedWith = keys.make()
            plaintext = false
            database.writeText("not a database, ".repeat(64))
            make()
            kept.put(SavedKeep.ENTRY, OLD_COPY)

            val wipe = wipe(keep)
            assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() }, what)

            assertFalse(database.exists(), what)
            assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY), what)
            assertNull(keyOnDisk.key, what)
        }
    }

    /**
     * "Erase and start over" says that everything goes. What an earlier wipe kept goes too, also when this wipe is
     * killed at its start.
     */
    @Test
    fun a_new_wipe_over_a_database_that_nobody_can_read_brings_no_older_notes_back() = runTest {
        for (killed in listOf(false, true)) {
            encryptedWith = keys.make()
            database.writeText("not a database, ".repeat(64))
            keys.erase()
            kept.put(SavedKeep.ENTRY, OLD_COPY)
            val steps = steps(keep)
            val end = hold(newWipe(if (killed) steps.endAfter(WipeStep.Marker) else steps))
            assertEquals(if (killed) WipeState.Failed(WipeStep.StopRuntime) else WipeState.Idle, end)
            if (killed) assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

            assertNothingRestored()
            startAnew()
        }
    }

    @Test
    fun an_older_copy_that_cannot_be_cleared_fails_the_wipe_until_it_is_gone() = runTest {
        encryptedWith = keys.make()
        database.writeText("not a database, ".repeat(64))
        keys.erase()
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val store = TroubledStore(kept).also { it.refuse = { true } }
        val wipe = newWipe(steps(keep(store)))

        assertEquals(WipeState.Failed(WipeStep.StopRuntime), hold(wipe))
        assertTrue(marker.exists())
        assertEquals(WipeState.Failed(WipeStep.StopRuntime), hold(wipe))

        store.refuse = { false }
        assertEquals(WipeState.Idle, hold(wipe))
        assertNothingRestored()
    }

    /**
     * The store refuses at the first try, and the process ends after it: what is left is on the disk only. Without
     * `app.db` nothing says at the next launch that the copy is not of this wipe, but the marker.
     */
    @Test
    fun an_older_copy_is_known_after_a_kill_with_and_without_the_database() = runTest {
        for (withDatabase in listOf(true, false)) {
            notesToKeep()
            kept.put(SavedKeep.ENTRY, OLD_COPY)
            val refusing = TroubledStore(kept).also { it.refuse = { true } }
            onDelete = { if (withDatabase) error("killed") }
            assertIs<WipeState.Failed>(hold(newWipe(steps(keep(refusing)))))
            if (withDatabase) database.writeText("not a database, ".repeat(64))
            assertEquals(withDatabase, database.exists())
            assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY))

            onDelete = {}
            // Still refused: the wipe must not finish over the old copy.
            assertEquals(false, withContext(Dispatchers.Default) { newWipe(steps(keep(refusing))).resumeIfMarked() })
            assertEquals(true, withContext(Dispatchers.Default) { newWipe(steps(keep(kept))).resumeIfMarked() })

            assertNothingRestored()
            startAnew()
        }
    }

    /**
     * Once the old copy went, the marker says so before the new one is made: a kill right after that costs no notes.
     */
    @Test
    fun a_copy_made_after_the_older_one_was_cleared_stays_after_a_kill() = runTest {
        notesToKeep()
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        var refusals = 1
        val once = TroubledStore(kept).also { it.refuse = { refusals-- > 0 } }
        onFiles = { error("killed") }

        assertEquals(WipeState.Failed(WipeStep.Files), hold(newWipe(steps(keep(once)))))
        onFiles = {}
        assertEquals(true, withContext(Dispatchers.Default) { newWipe(steps(keep(kept))).resumeIfMarked() })

        assertRestored("Gate code 4417")
    }

    private fun TestScope.newWipe(steps: WipeSteps) =
        DefaultWipeService(marker, steps, backgroundScope, MonotonicClock { testScheduler.currentTime }) {}

    /** The user holds the button to the end; gives what the wipe ended with. */
    private suspend fun hold(wipe: DefaultWipeService): WipeState {
        press(wipe)
        return ended(wipe)
    }

    /**
     * On the thread of the test, which runs the timer too, as the main thread does in the app. Pressed on another
     * thread, the hold could be over in virtual time before the check.
     */
    private fun press(wipe: DefaultWipeService) {
        wipe.holdStarted()
        assertIs<WipeState.Holding>(wipe.state.value)
    }

    private suspend fun ended(wipe: DefaultWipeService): WipeState =
        wipe.state.first { it is WipeState.Failed || it == WipeState.Idle }

    @Test
    fun a_key_store_that_refuses_only_for_a_moment_costs_no_notes() = runTest {
        notesToKeep()
        keys.refusals = 3

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertEquals(0, keys.refusals)
        assertRestored("Gate code 4417")
    }

    /** Whoever wipes has to hand over the phone: the notes that could be kept are worth less than the wipe. */
    @Test
    fun a_key_store_that_refuses_costs_the_notes_and_not_the_wipe() = runTest {
        notesToKeep()
        keys.unavailable = true

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertFalse(database.exists())
        assertNull(kept.get(SavedKeep.ENTRY))
        assertNull(keyOnDisk.key)
    }

    @Test
    fun a_key_store_that_refuses_leaves_the_copy_that_this_wipe_made_before() = runTest {
        notesToKeep()
        kept.put(SavedKeep.ENTRY, SavedKeep.encode(listOf(SavedItem("Made before the kill", from = null))))
        keys.unavailable = true

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        keys.unavailable = false
        assertRestored("Made before the kill")
    }

    /**
     * It answers neither the read nor the erase. What it was asked comes through later, as on a phone that was only
     * stuck.
     */
    @Test
    fun a_silent_key_store_saves_nothing_else_and_a_later_try_finishes_the_wipe() = runTest {
        val before = graph()
        keptFile(before)
        val old = notesToKeep()
        val silence = CountDownLatch(1).also { keys.silence = it }
        val wipe = wipe(keep, FileSwitch(fileDisk).also { it.attach(before.fileStore) })

        assertIs<AppStart.WipeUnfinished>(withContext(Dispatchers.Default) { withTimeout(30_000) { launch(wipe) } })

        assertEquals(WipeState.Failed(WipeStep.Keys), wipe.state.value)
        assertTrue(marker.exists())
        assertFalse(database.exists())
        assertFilesGone()
        assertEquals(1, filesErased)
        assertEquals(1, tracesCleared)
        assertEquals(KeyVaultResult.Absent, DefaultKeyVault(secrets).identity())
        assertFailsWith<CancellationException> { before.settingsRepository.setTheme(ThemeMode.Light) }
        assertFalse(database.exists(), "the wiped graph makes no new one")

        keys.silence = null
        silence.countDown()
        assertIs<AppStart.Ready>(withContext(Dispatchers.Default) { launch(wipe) })
        assertFalse(marker.exists())
        val new = keyOnDisk.key
        assertFalse(old.contentEquals(new))
        withContext(Dispatchers.Default) { delay(300) }
        assertTrue(new.contentEquals(keyOnDisk.key), "no late erase takes the key of the new identity")
    }

    /** Three stores: one that hangs costs what is in it, and the others are erased or filled all the same. */
    @Test
    fun a_silent_store_of_the_identity_saves_neither_the_database_nor_costs_it_the_notes() = runTest {
        notesToKeep()
        val silent = SilentStore(secrets)
        val wipe = wipe(steps(keep, store = silent))

        assertEquals(false, withContext(Dispatchers.Default) { withTimeout(30_000) { wipe.resumeIfMarked() } })

        assertEquals(WipeState.Failed(WipeStep.Keys), wipe.state.value)
        assertFalse(database.exists())
        assertNull(keyOnDisk.key)
        assertEquals(1, filesErased)
        assertEquals(setOf(SavedKeep.ENTRY), kept.filled())

        silent.silence.countDown()
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        assertEquals(emptySet(), secrets.filled())
        assertRestored("Gate code 4417")
    }

    /** The late answers erase the store and fill it again; the try after them starts once they are over. */
    @Test
    fun a_silent_store_of_the_kept_notes_saves_no_key_and_no_database() = runTest {
        notesToKeep()
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val silent = SilentStore(kept)
        val wipe = newWipe(steps(keep(silent)))

        press(wipe)
        assertEquals(
            WipeState.Failed(WipeStep.StopRuntime),
            withContext(Dispatchers.Default) { withTimeout(30_000) { ended(wipe) } },
        )

        assertTrue(marker.exists())
        assertFalse(database.exists())
        assertNull(keyOnDisk.key)
        assertEquals(emptySet(), secrets.filled())
        assertEquals(1, filesErased)
        assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY))

        silent.silence.countDown()
        assertEquals(WipeState.Idle, hold(wipe))
        assertNothingRestored()
    }

    @Test
    fun a_kill_between_the_erase_of_the_stores_leaves_the_notes_and_no_key() = runTest {
        notesToKeep()
        val refusing = TroubledStore(secrets).also { it.refuse = { true } }
        assertEquals(false, withContext(Dispatchers.Default) { wipe(steps(keep, store = refusing)).resumeIfMarked() })
        assertNull(keyOnDisk.key)
        assertIs<KeyVaultResult.Present<*>>(DefaultKeyVault(secrets).identity())

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })

        assertEquals(emptySet(), secrets.filled())
        assertRestored("Gate code 4417")
    }

    /** A restore that is still on its way when the next wipe comes: its last erase must not take the new copy. */
    @Test
    fun a_restore_that_a_wipe_overtakes_does_not_erase_the_new_copy() = runTest {
        notesToKeep()
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val reached = CompletableDeferred<Unit>()
        val goOn = CountDownLatch(1)
        val keep = keep(kept)
        // The rows were written when the cancellation came, so this returns as if nothing had happened.
        keep.attach {
            reached.complete(Unit)
            goOn.await()
        }
        reached.await()

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })
        goOn.countDown()
        withContext(Dispatchers.Default) { delay(300) }

        assertRestored("Gate code 4417")
    }

    /**
     * The launch hangs in the store, and the user holds C11 over it. The key goes at once, and what the launch still
     * makes goes with the next try.
     */
    @Test
    fun a_launch_that_hangs_does_not_keep_the_key_from_the_wipe_and_leaves_none_behind() = runTest {
        val making = CountDownLatch(1).also { keys.beforeMake = it }
        val wipe = newWipe(steps(keep))
        val launcher = launcher(wipe)
        assertTrue(assertIs<AppStart.DatabaseClosed>(launcher.answered()).opensLater)
        keyOnDisk.key = ByteArray(DatabaseKey.SIZE)

        assertEquals(WipeState.Failed(WipeStep.Keys), hold(wipe))
        assertNull(keyOnDisk.key, "erased beside the call that hangs")
        assertEquals(1, filesErased)

        making.countDown()
        assertEquals(WipeState.Idle, hold(wipe))
        assertNull(keyOnDisk.key, "the late key is gone")
        assertIs<AppStart.DatabaseClosed>(launcher.start.value, "and made no graph")
        assertFalse(database.exists())
    }

    /**
     * ADR-006 §5: a key that is really damaged is told after three reads, which on a slow phone is later than the wipe
     * waits.
     */
    @Test
    fun a_damaged_key_that_is_told_too_late_does_not_fail_the_wipe() = runTest {
        notesToKeep()
        keys.damaged = true
        keys.slowRead = AppWipeSteps.KEY_WAIT_MILLIS + 100

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertFalse(database.exists())
        assertNull(keyOnDisk.key)
    }

    @Test
    fun whatever_part_fails_the_others_are_erased_and_the_next_try_finishes() = runTest {
        val troubles =
            listOf<Triple<WipeStep, () -> Unit, () -> Unit>>(
                Triple(WipeStep.StopRuntime, { onStop = { error("refused") } }, { onStop = {} }),
                Triple(WipeStep.Keys, { keys.eraseFails = true }, { keys.eraseFails = false }),
                Triple(WipeStep.Database, { onDelete = { error("refused") } }, { onDelete = {} }),
                Triple(WipeStep.Files, { onFiles = { error("refused") } }, { onFiles = {} }),
                Triple(WipeStep.SystemTraces, { onTraces = { error("refused") } }, { onTraces = {} }),
            )
        for ((step, fail, mend) in troubles) {
            val old = notesToKeep()
            val before = graph()
            // Its database is open, as in an app that runs.
            before.settingsRepository.setTheme(ThemeMode.Dark)
            filesErased = 0
            tracesCleared = 0
            fail()
            val wipe = wipe(keep)

            assertEquals(false, withContext(Dispatchers.Default) { wipe.resumeIfMarked() }, "$step")

            assertEquals(WipeState.Failed(step), wipe.state.value)
            assertTrue(marker.exists(), "$step")
            assertFalse(database.exists(), "$step")
            assertEquals(KeyVaultResult.Absent, DefaultKeyVault(secrets).identity(), "$step")
            if (step != WipeStep.Keys) assertNull(keyOnDisk.key, "$step")
            assertEquals(1, filesErased, "$step")
            assertEquals(1, tracesCleared, "$step")
            assertFailsWith<CancellationException>("$step") { before.settingsRepository.setTheme(ThemeMode.Light) }

            mend()
            assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() }, "$step")
            assertFalse(marker.exists(), "$step")
            assertNull(keyOnDisk.key, "$step")
            assertRestored("Gate code 4417")
            assertFalse(old.contentEquals(keyOnDisk.key), "$step")
            startAnew()
        }
    }

    /**
     * A full disk: the old copy can only be cleared once the database is gone. The process ends before the next try
     * could do it.
     */
    @Test
    fun an_older_copy_goes_as_soon_as_the_disk_has_room_and_does_not_come_back_after_a_kill() = runTest {
        notesToKeep()
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val store = TroubledStore(kept).also { it.refuse = { database.exists() } }

        assertEquals(WipeState.Failed(WipeStep.StopRuntime), hold(newWipe(steps(keep(store)))))

        assertNull(kept.get(SavedKeep.ENTRY))
        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep(kept)).resumeIfMarked() })
        assertNothingRestored()
    }

    /**
     * The store on a full disk: its platform key is gone, but it still knows the old key, in memory too. Nothing may be
     * made with that one.
     */
    @Test
    fun a_key_that_is_not_erased_fails_the_wipe_and_never_comes_back_in_the_same_process() = runTest {
        val old = notesToKeep()
        keys.eraseFails = true
        val wipe = wipe(keep)

        assertIs<AppStart.WipeUnfinished>(
            withContext(Dispatchers.Default) { launch(wipe) },
            "nothing opens a database before the erase went through",
        )
        assertEquals(WipeState.Failed(WipeStep.Keys), wipe.state.value)
        assertFalse(database.exists())

        keys.eraseFails = false
        assertIs<AppStart.Ready>(withContext(Dispatchers.Default) { launch(wipe) })
        assertFalse(old.contentEquals(keyOnDisk.key))
        assertFalse(old.contentEquals(encryptedWith))
        assertRestored("Gate code 4417")
    }

    /** The process ends after a step; the next one has only what is on the disk. */
    @Test
    fun killed_after_any_step_the_next_launch_finishes_the_wipe_with_a_new_key_and_the_notes() = runTest {
        for (step in WipeStep.entries.minus(WipeStep.Finish)) {
            val old = notesToKeep()
            assertIs<KeyVaultResult.Present<*>>(DefaultKeyVault(secrets).identity())
            marker.write()
            val killed =
                DefaultWipeService(
                    marker,
                    steps(keep(kept)).endAfter(step),
                    backgroundScope,
                    MonotonicClock { testScheduler.currentTime },
                ) {}
            assertEquals(false, withContext(Dispatchers.Default) { killed.resumeIfMarked() }, "$step")

            keys = ProcessKeys(keyOnDisk)
            keyCalls = StoreCalls()
            databases.next()
            val next =
                DefaultWipeService(
                    marker,
                    steps(keep(kept)),
                    backgroundScope,
                    MonotonicClock { testScheduler.currentTime },
                ) {}
            assertIs<AppStart.Ready>(withContext(Dispatchers.Default) { launch(next) }, "$step")

            assertFalse(marker.exists(), "$step")
            assertEquals(KeyVaultResult.Absent, DefaultKeyVault(secrets).identity(), "$step")
            assertFalse(old.contentEquals(keyOnDisk.key), "$step")
            assertFalse(old.contentEquals(encryptedWith), "$step")
            assertRestored("Gate code 4417")
            startAnew()
        }
    }

    /** For the next round of a test: no database, and nothing over the old one. */
    private suspend fun startAnew() {
        databases.seal()
        databases.awaitIdle()
        listOf("", "-wal", "-shm", "-journal").forEach { File(database.path + it).delete() }
        databases.next()
    }

    private fun WipeSteps.endAfter(last: WipeStep): WipeSteps {
        val all = this
        fun check(step: WipeStep) = check(step <= last) { "killed" }
        return object : WipeSteps {
            override suspend fun begin() = all.begin()

            override suspend fun stopRuntime() = check(WipeStep.StopRuntime).let { all.stopRuntime() }

            override suspend fun eraseKeys() = check(WipeStep.Keys).let { all.eraseKeys() }

            override suspend fun eraseDatabase() = check(WipeStep.Database).let { all.eraseDatabase() }

            override suspend fun eraseFiles() = check(WipeStep.Files).let { all.eraseFiles() }

            override suspend fun clearSystemTraces() {
                check(WipeStep.SystemTraces)
                all.clearSystemTraces()
                // Before the marker goes, which is the last step.
                error("killed")
            }
        }
    }

    /** An identity and a note that the user keeps, in a database with a key; gives the key. */
    private suspend fun notesToKeep(): ByteArray {
        val graph = graph()
        graph.identityRepository.state.first { it != IdentityState.Loading }
        graph.identityRepository.prepare()
        assertEquals(true, graph.identityRepository.finish("Sam", avatar = null))
        graph.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        graph.savedMessages.setEraseOnWipe(false)
        return encryptedWith!!
    }

    @Test
    fun a_database_that_does_not_answer_holds_the_wipe_only_for_the_copy_limit() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        val answer = CountDownLatch(1)
        onRead = { answer.await(SavedKeep.KEEP_MILLIS * 6, TimeUnit.MILLISECONDS) }

        val finished =
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(SavedKeep.KEEP_MILLIS * 4) { wipe(keep).resumeIfMarked() }
            }
        answer.countDown()

        assertEquals(true, finished)
        assertNothingRestored()
    }

    @Test
    fun a_choice_that_cannot_be_read_erases_and_an_old_copy_is_not_restored() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        onRead = { error("disk") }

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertNothingRestored()
    }

    @Test
    fun notes_too_large_for_the_memory_do_not_stop_the_wipe() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        onRead = { throw OutOfMemoryError("test") }

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertFalse(database.exists())
        assertNothingRestored()
    }

    @Test
    fun a_copy_that_fails_half_way_leaves_nothing() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        // The value lands and the write still reports a failure, as a commit that fails after its rename could.
        val store = TroubledStore(kept).also { it.failAfter = { value -> value.isNotEmpty() } }
        val keep = keep(store)

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })

        assertNothingRestored()
    }

    @Test
    fun a_copy_slower_than_its_limit_is_cleared_even_when_it_lands_later() = runTest {
        val before = graph()
        before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null)))
        before.savedMessages.setEraseOnWipe(false)
        val store = TroubledStore(kept).also { it.slow = { value -> value.isNotEmpty() } }
        val keep = keep(store)

        assertEquals(true, withContext(Dispatchers.Default) { wipe(keep).resumeIfMarked() })
        withContext(Dispatchers.Default) { store.idle() }

        assertEquals(1, store.landedCopies, "the cancelled write did land")
        assertNothingRestored()
    }

    @Test
    fun a_kept_text_that_cannot_be_stored_does_not_bring_the_others_back_at_every_launch() = runTest {
        kept.put(
            SavedKeep.ENTRY,
            SavedKeep.encode(listOf(SavedItem("Gate code 4417", from = null), SavedItem(" ", from = null))),
        )

        assertRestored("Gate code 4417")
    }

    @Test
    fun a_restore_that_cannot_clear_the_entry_runs_once_and_the_users_later_choice_stays() = runTest {
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val refused = CompletableDeferred<Unit>()
        val store = TroubledStore(kept).also { it.refuse = { refused.complete(Unit) } }
        val graph = graph()
        keep(store).attach(graph.savedRestore)
        refused.await()
        assertEquals(listOf("Old note"), savedTexts(graph))
        assertEquals(false, graph.savedMessages.eraseOnWipe.first())
        assertEquals(OLD_COPY, kept.get(SavedKeep.ENTRY))

        graph.savedMessages.setEraseOnWipe(true)
        // The next launch, over the same database and with a store that works again.
        keep(kept).attach(graph().savedRestore)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (kept.get(SavedKeep.ENTRY) != null) delay(10) } }

        assertEquals(listOf("Old note"), savedTexts(graph))
        assertEquals(true, graph.savedMessages.eraseOnWipe.first())
    }

    @Test
    fun a_choice_made_before_a_late_restore_stays() = runTest {
        kept.put(SavedKeep.ENTRY, OLD_COPY)
        val graph = graph()
        graph.savedMessages.setEraseOnWipe(true)

        keep(kept).attach(graph.savedRestore)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (kept.get(SavedKeep.ENTRY) != null) delay(10) } }

        assertEquals(listOf("Old note"), savedTexts(graph))
        assertEquals(true, graph.savedMessages.eraseOnWipe.first())
    }

    @Test
    fun the_kept_entry_round_trips_any_text() {
        val items = listOf(SavedItem("line one\nline two\ttab", from = null), SavedItem("Привет 👋", from = "-"))
        assertEquals(items, SavedKeep.decode(SavedKeep.encode(items)))
        assertEquals(emptyList(), SavedKeep.decode(SavedKeep.encode(emptyList())))
        assertEquals(null, SavedKeep.decode("something else"))
    }

    private fun keep(store: ErasableSecretStore) =
        SavedKeep(store, CoroutineScope(SupervisorJob() + Dispatchers.Default), wipePending = marker::exists)

    /** A wipe that a kill interrupted after the marker. */
    private fun TestScope.wipe(keep: SavedKeep, files: FileSwitch = FileSwitch(fileDisk)) = wipe(steps(keep, files))

    private fun TestScope.wipe(steps: WipeSteps) =
        DefaultWipeService(
            marker.also { it.write() },
            steps,
            backgroundScope,
            MonotonicClock { testScheduler.currentTime },
        ) {}

    /** The launch after the wipe: no copy, no notes, and the switch at its default. */
    private suspend fun assertNothingRestored() {
        assertNull(kept.get(SavedKeep.ENTRY))
        databases.next()
        val after = graph()
        keep(kept).attach(after.savedRestore)
        withContext(Dispatchers.Default) { delay(300) }
        assertEquals(emptyList(), savedTexts(after))
        assertEquals(true, after.savedMessages.eraseOnWipe.first())
    }

    /** The launch after the wipe puts [texts] back and switches the setting off again. */
    private suspend fun assertRestored(vararg texts: String) {
        databases.next()
        val after = graph()
        keep(kept).attach(after.savedRestore)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (kept.get(SavedKeep.ENTRY) != null) delay(10) } }
        assertEquals(texts.toList(), savedTexts(after))
        assertEquals(false, after.savedMessages.eraseOnWipe.first())
    }

    private suspend fun saved(graph: WipeTestGraph) =
        graph.chatHistory.history(graph.savedMessages.chat(), HistoryPlace.Newest).window.map {
            it.entries.filterIsInstance<ChatMessage>()
        }

    private suspend fun savedTexts(graph: WipeTestGraph) = saved(graph).first().map { it.text }

    private fun steps(
        keep: SavedKeep = this.keep,
        files: FileSwitch = FileSwitch(fileDisk),
        store: ErasableSecretStore = secrets,
    ) =
        AppWipeSteps(
            store,
            keys,
            keyCalls,
            RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default)),
            databases,
            keep,
            marker,
            object : PlatformWipe {
                override fun stopService() = onStop()

                override fun databaseExists() = database.exists()

                override val databaseFile = file

                // As androidSavedToKeep, which needs an Android Context: read-only, and the app's own statements.
                override suspend fun savedToKeep(key: DatabaseKey): List<SavedToKeep>? {
                    onRead()
                    // sqlite-jdbc's open_mode flags: 1 is SQLITE_OPEN_READONLY, without CREATE.
                    val readOnly = Properties().apply { setProperty("open_mode", "1") }
                    return DriverManager.getConnection("jdbc:sqlite:${database.path}", readOnly).use { connection ->
                        savedToKeep { sql ->
                            connection.createStatement().use { statement ->
                                statement.executeQuery(sql).use { rows ->
                                    buildList {
                                        while (rows.next()) add(
                                            List(rows.metaData.columnCount) { rows.getString(it + 1) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // The same files as deleteAndroidDatabase (core:database tests it), in the same order.
                override fun deleteDatabase() {
                    database.delete()
                    onDelete()
                    listOf("-wal", "-shm", "-journal").forEach { File(database.path + it).delete() }
                }

                override fun deleteFiles() {
                    filesErased++
                    onFiles()
                }

                override suspend fun clearSystemTraces() {
                    tracesCleared++
                    onTraces()
                }
            },
            AudioSwitch(),
            files,
        )

    /** Over the key that is stored, or a new one, as a launch gives it. */
    private fun graph(): WipeTestGraph =
        createGraphFactory<WipeTestGraph.Factory>()
            .create(
                databases.current(
                    DatabaseDriverFactory {
                        DriverResult.Ok(
                            JdbcSqliteDriver(
                                "jdbc:sqlite:${database.path}",
                                Properties(),
                                AppDatabase.Schema.synchronous(),
                            ),
                        )
                    },
                    check = { FileCondition.Whole },
                ),
                secrets,
                fileDisk,
            )
            .also { encryptedWith = runBlocking { keys.make() } }
}

@DependencyGraph(
    AppScope::class,
    excludes =
        [
            AndroidAudioBindings::class,
            AndroidChatBindings::class,
            AndroidMediaBindings::class,
            AndroidFileBindings::class,
            MediaBindings::class,
        ],
)
internal interface WipeTestGraph : AppGraph, HostAudio, HostPhotos {
    val savedMessages: SavedMessagesRepository
    val chatDrafts: ChatDraftRepository
    val groups: GroupRepository
    val chatComponent: ChatComponent.Factory

    @Provides fun presence(): AppPresence = ScreenPresence(MutableStateFlow(true))

    @Provides fun backgroundWork(): BackgroundWork = BackgroundWork(chosenByUser = true)

    @Provides
    fun appLanguage(): AppLanguage =
        object : AppLanguage {
            override val isChoosable = true

            override fun open() = Unit
        }

    @Provides fun radio(): BleRadio = QuietRadio

    @Provides
    fun bluetooth(): BluetoothAccess =
        object : BluetoothAccess {
            override val permission = MutableStateFlow(BluetoothPermission.Denied)

            override suspend fun request() = BluetoothPermission.Denied

            override fun openSettings() = Unit
        }

    @Provides
    fun notifications(): NotificationAccess =
        object : NotificationAccess {
            override val permission = MutableStateFlow(NotificationPermission.Denied)
            override val controlsLockScreenText = true

            override suspend fun request() = NotificationPermission.Denied

            override fun openSettings() = Unit
        }

    @Provides fun version(): AppVersion = AppVersion("test")

    @Provides
    fun wipe(): WipeService =
        object : WipeService {
            override val state = MutableStateFlow<WipeState>(WipeState.Idle)

            override fun holdStarted() = Unit

            override fun holdReleased() = Unit

            override fun countdownStarted() = Unit

            override fun countdownCancelled() = Unit
        }

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides database: DatabaseDriverFactory,
            @Provides secrets: SecretStore,
            @Provides files: FileDisk,
        ): WipeTestGraph
    }
}

internal class KeyOnDisk {
    @Volatile var key: ByteArray? = null
}

/**
 * The store of the key as one process sees it: like KSafe it reads the disk once and answers from memory until an erase
 * went through.
 */
internal class ProcessKeys(private val disk: KeyOnDisk) : DatabaseKeyStore {
    @Volatile private var memory = disk.key

    /** The last key that [read] gave. */
    @Volatile var given: ByteArray? = null
    @Volatile var unavailable = false
    @Volatile var damaged = false

    /** While it is there every call blocks its thread until it opens, as KSafe does when the Keystore hangs. */
    @Volatile var silence: CountDownLatch? = null

    /** Blocks between the read and the new key. */
    @Volatile var beforeMake: CountDownLatch? = null
    @Volatile var slowRead = 0L

    /** How many reads are still refused. */
    @Volatile var refusals = 0
    @Volatile var eraseFails = false
    private val random = SecureRandom()

    override suspend fun read(): DatabaseKeyState {
        silence?.await()
        Thread.sleep(slowRead)
        return answer()
    }

    private fun answer(): DatabaseKeyState =
        when {
            refusals > 0 -> DatabaseKeyState.Unavailable.also { refusals-- }
            unavailable -> DatabaseKeyState.Unavailable
            damaged -> DatabaseKeyState.Damaged
            else -> memory?.also { given = it }?.let(DatabaseKeyState::Present) ?: DatabaseKeyState.Absent
        }

    override suspend fun readOrMake(): DatabaseKeyState {
        beforeMake?.await()
        if (!unavailable && memory == null)
            memory = ByteArray(DatabaseKey.SIZE).also(random::nextBytes).also { disk.key = it }
        return read()
    }

    suspend fun make(): ByteArray = assertIs<DatabaseKeyState.Present>(readOrMake()).key

    override suspend fun erase() {
        silence?.await()
        if (eraseFails) throw KeyNotErased(platformKeyLeft = false, IOException("no space left"))
        memory = null
        disk.key = null
        damaged = false
    }
}

internal class MapSecretStore : ErasableSecretStore {
    private val values = ConcurrentHashMap<String, String>()

    override suspend fun get(key: String) = values[key]

    override suspend fun put(key: String, value: String) {
        values[key] = value
    }

    override suspend fun erase() = values.clear()

    fun filled(): Set<String> = values.filterValues { it.isNotEmpty() }.keys
}

private val OLD_COPY = SavedKeep.encode(listOf(SavedItem("Old note", from = null)))

/** Every call blocks its thread until [silence] opens, and then goes through, as KSafe does when the Keystore hangs. */
private class SilentStore(private val store: ErasableSecretStore) : ErasableSecretStore {
    val silence = CountDownLatch(1)

    override suspend fun get(key: String): String? {
        silence.await()
        return store.get(key)
    }

    override suspend fun put(key: String, value: String) {
        silence.await()
        store.put(key, value)
    }

    override suspend fun erase() {
        silence.await()
        store.erase()
    }
}

/**
 * [store] with trouble. Writes run one after another and a cancelled caller does not take its write back, as in KSafe,
 * whose writes go through one queue.
 */
private class TroubledStore(private val store: ErasableSecretStore) : ErasableSecretStore {
    @Volatile var refuse: (String) -> Boolean = { false }
    @Volatile var failAfter: (String) -> Boolean = { false }
    @Volatile var slow: (String) -> Boolean = { false }
    @Volatile var landedCopies = 0
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Mutex()

    override suspend fun get(key: String) = store.get(key)

    override suspend fun put(key: String, value: String) {
        write(value) { store.put(key, value) }
    }

    /** The predicates get "" for it. */
    override suspend fun erase() = write("") { store.erase() }

    private suspend fun write(value: String, change: suspend () -> Unit) {
        if (refuse(value)) throw IOException("refused")
        writer
            .async(start = CoroutineStart.UNDISPATCHED) {
                queue.withLock {
                    if (slow(value)) delay(SavedKeep.KEEP_MILLIS + 500)
                    change()
                    if (value.isNotEmpty()) landedCopies++
                    if (failAfter(value)) throw IOException("failed late")
                }
            }
            .await()
    }

    suspend fun idle() = queue.withLock {}
}

internal class MemoryMarker : WipeMarker {
    private var written: Boolean? = null

    override fun exists() = written != null

    override fun earlierLeft() = written

    override fun write(earlierLeft: Boolean) {
        written = earlierLeft
    }

    override fun delete() {
        written = null
    }
}

internal object QuietRadio : BleRadio {
    override val events: Flow<RadioEvent> = emptyFlow()

    override fun startScan() = Unit

    override fun stopScan() = Unit

    override fun startAdvertising() = Unit

    override fun stopAdvertising() = Unit

    override fun connect(ref: RadioDeviceRef.Remote) = Unit

    override fun disconnect(ref: RadioDeviceRef) = Unit

    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Disconnected
}
