package com.yet1other.bit.vault

import com.yet1other.bit.common.state.RandomBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

/** The crypto-erase of the identity (ADR-039, ADR-052), over a phone whose stores behave as KSafe's do. */
class ErasableSecretStoreTest {

    private class Killed : Error("killed")

    /** What outlives the process: the files with their entries, each closed with a platform key, and those keys. */
    private class Phone {
        val files = HashMap<String, HashMap<String, Pair<Int, String>>>()
        val keys = HashMap<String, Int>()
        private var made = 0
        private var step = 0

        /** The process ends before the change of this number. */
        var killAt = Int.MAX_VALUE
            set(value) {
                field = value
                step = 0
            }

        var fullDisk = false
        var refuses: Exception? = null

        /** Whether the change was the last one that this process made. */
        fun change(what: () -> Unit) {
            if (++step >= killAt) throw Killed()
            what()
        }

        /** KSafe makes a key by itself after this many of the next clears. */
        var keysBesides = 0

        fun newKey(file: String): Int = keys.getOrPut(file) { ++made }

        /** What somebody with [copy] of a file and the keys that are on the phone now can read. */
        fun opens(copy: Map<String, Pair<Int, String>>) =
            copy.values.filter { it.first in keys.values }.map { it.second }
    }

    /** One KSafe instance: it keeps the platform key in memory until [clear]. */
    private class Safe(private val phone: Phone, private val file: String) : SecretStore, PlatformKeys {
        private var memory: Int? = phone.keys[file]
        private val entries
            get() = phone.files.getOrPut(file) { HashMap() }

        override suspend fun get(key: String): String? {
            val (closedWith, value) = entries[key] ?: return null
            if (closedWith != memory) throw SecretDamagedException()
            return value.ifEmpty { null }
        }

        override suspend fun put(key: String, value: String) {
            yield()
            if (phone.fullDisk) error("no space left")
            phone.change {
                val with = memory ?: phone.newKey(file).also { memory = it }
                entries[key] = with to value
            }
        }

        override suspend fun delete(key: String) = phone.change { entries.remove(key) }

        suspend fun clear() {
            yield()
            if (phone.fullDisk) error("no space left")
            phone.change { entries.clear() }
            yield()
            phone.change { phone.keys.remove(file) }
            memory = null
            if (phone.keysBesides > 0) {
                phone.keysBesides--
                memory = phone.newKey(file)
            }
        }

        override fun exists(): Boolean = phone.refuses?.let { throw it } ?: (file in phone.keys)

        override fun destroy(): Boolean {
            phone.refuses?.let { throw it }
            val found = file in phone.keys
            if (found) phone.change { phone.keys.remove(file) }
            return found
        }
    }

    /** The stores of a process that has just started. */
    private class App(phone: Phone) {
        private var next = 0
        private val random = RandomBytes { size -> ByteArray(size) { (++next).toByte() } }

        private fun store(phone: Phone, file: String): ErasableSecretStore =
            Safe(phone, file).let { DefaultErasableSecretStore(file, it, it::clear, it) }

        val secrets = store(phone, SECRETS_FILE)
        val keep = store(phone, SAVED_KEEP_FILE)
        val database: DatabaseKeyStore =
            Safe(phone, DefaultDatabaseKeyStore.FILE).let { DefaultDatabaseKeyStore(it, it::clear, it, random) }
        val vault = DefaultKeyVault(secrets)

        /**
         * The rules of ADR-052 and ADR-006 §5 as the app's wipe has them: the copy first, and not again once the key of
         * the database is gone.
         */
        suspend fun wipe(notes: String?) {
            if (database.read() is DatabaseKeyState.Present) {
                keep.erase()
                notes?.let { keep.put(NOTES, it) }
            }
            database.erase()
            secrets.erase()
        }
    }

    private suspend fun lived(phone: Phone): IdentityKeys =
        App(phone).run {
            database.readOrMake()
            secrets.put("group.index", "groups")
            assertIs<KeyVaultResult.Present<IdentityKeys>>(vault.createIdentity()).value
        }

    @Test
    fun aCopyOfTheFileFromBeforeTheEraseCannotBeRead() = runTest {
        val phone = Phone()
        lived(phone)
        val copy = phone.files.getValue(SECRETS_FILE).toMap()
        assertTrue(phone.opens(copy).any { it.length == 128 }, "with the key it can")

        val app = App(phone)
        app.secrets.erase()

        assertEquals(emptyList(), phone.opens(copy))
        assertEquals(KeyVaultResult.Absent, app.vault.identity())
        app.vault.createIdentity()
        assertEquals(emptyList(), phone.opens(copy), "nor with the key of the next identity")
    }

    @Test
    fun aNewIdentityRightAfterTheEraseIsThereAfterARestartToo() = runTest {
        for (restarts in listOf(false, true)) {
            val phone = Phone()
            val old = lived(phone)
            var app = App(phone)
            app.secrets.erase()
            if (restarts) app = App(phone)
            val new = assertIs<KeyVaultResult.Present<IdentityKeys>>(app.vault.createIdentity()).value
            assertNotEquals(old.fingerprint.toList(), new.fingerprint.toList())
            val read = assertIs<KeyVaultResult.Present<IdentityKeys>>(App(phone).vault.identity()).value
            assertContentEquals(new.fingerprint, read.fingerprint)
        }
    }

    /** As at the start of the app, where a wipe that was cut short goes on. */
    @Test
    fun aKeyThatKSafeMakesDuringTheEraseGoesTooAndTheNextIdentityStays() = runTest {
        for (besides in 1..4) {
            val phone = Phone()
            lived(phone)
            phone.keysBesides = besides
            val app = App(phone)
            app.secrets.erase()
            assertNull(phone.keys[SECRETS_FILE])
            assertIs<KeyVaultResult.Present<IdentityKeys>>(app.vault.createIdentity(), "$besides")
            assertIs<KeyVaultResult.Present<IdentityKeys>>(App(phone).vault.identity())
        }
    }

    /** Killed before every change it makes, then done again: with notes to keep and without. */
    @Test
    fun aWipeThatWasKilledAnywhereEndsAndKeepsTheNotes() = runTest {
        for (notes in listOf("notes", null)) {
            var at = 1
            while (true) {
                val phone = Phone()
                lived(phone)
                App(phone).keep.put(NOTES, "of an earlier wipe")
                val copies = phone.files.mapValues { it.value.toMap() }
                phone.killAt = at
                val ended = runCatching { App(phone).wipe(notes) }.exceptionOrNull()
                phone.killAt = Int.MAX_VALUE
                val app = App(phone)
                app.wipe(notes)

                assertEquals(notes, app.keep.get(NOTES), "killed at $at")
                assertEquals(notes, App(phone).keep.get(NOTES), "killed at $at, after a restart")
                assertEquals(DatabaseKeyState.Absent, app.database.read())
                assertEquals(KeyVaultResult.Absent, app.vault.identity())
                for ((file, copy) in copies) assertEquals(emptyList(), phone.opens(copy), "$file, killed at $at")
                assertIs<KeyVaultResult.Present<IdentityKeys>>(app.vault.createIdentity())
                assertIs<KeyVaultResult.Present<IdentityKeys>>(App(phone).vault.identity())
                assertEquals(notes, App(phone).keep.get(NOTES), "the new identity leaves them")
                if (ended == null) break
                assertIs<Killed>(ended)
                at++
            }
            assertTrue(at > 6, "$at changes: two in each of the three stores at least")
        }
    }

    /** What a kill leaves is never taken for an identity, and never waits. */
    @Test
    fun entriesWithoutTheirKeyAreDamagedAndThoseWithItAreThere() = runTest {
        val phone = Phone()
        lived(phone)
        phone.keys.remove(SECRETS_FILE)
        val app = App(phone)
        assertIs<KeyVaultResult.Failed>(app.vault.identity())
        assertFailsWith<SecretDamagedException> { app.secrets.get("group.index") }
        app.secrets.erase()
        assertEquals(KeyVaultResult.Absent, app.vault.identity())
    }

    /**
     * KSafe goes on with the key in its memory then. An identity closed with that would be there after the next start
     * and never open.
     */
    @Test
    fun nothingIsStoredWithAKeyThatIsGone() = runTest {
        val phone = Phone()
        lived(phone)
        val app = App(phone)
        app.secrets.put("group.index", "groups") // the key was seen in this process
        phone.fullDisk = true
        assertEquals(false, assertFailsWith<KeyNotErased> { app.secrets.erase() }.platformKeyLeft)
        phone.fullDisk = false
        phone.files.clear()

        assertEquals(KeyVaultResult.Unavailable, app.vault.createIdentity())
        assertEquals(setOf(DefaultErasableSecretStore.FIRST), phone.files.getValue(SECRETS_FILE).keys)
        val next = App(phone)
        assertEquals(KeyVaultResult.Absent, next.vault.identity(), "a restart is enough")
        assertIs<KeyVaultResult.Present<IdentityKeys>>(next.vault.createIdentity())

        app.secrets.erase()
        assertIs<KeyVaultResult.Present<IdentityKeys>>(
            app.vault.createIdentity(),
            "and so is an erase that goes through",
        )
        assertIs<KeyVaultResult.Present<IdentityKeys>>(App(phone).vault.identity())
    }

    @Test
    fun aKeyStoreThatRefusesFailsTheEraseAndHoldsBackAnIdentity() = runTest {
        val phone = Phone()
        val app = App(phone)
        for (refusal in
            listOf(IllegalStateException("Keychain error -25308"), IllegalStateException("Keychain error -25291"))) {
            phone.refuses = refusal
            assertEquals(KeyVaultResult.Unavailable, app.vault.createIdentity())
            assertTrue(assertFailsWith<KeyNotErased> { app.secrets.erase() }.platformKeyLeft)
        }
        phone.refuses = IllegalStateException("a key is left in the Keystore")
        assertIs<KeyVaultResult.Failed>(app.vault.createIdentity())
        phone.refuses = null
        assertIs<KeyVaultResult.Present<IdentityKeys>>(app.vault.createIdentity())
    }

    /**
     * A write between the two halves of the erase would make a key that the second half deletes behind KSafe's back.
     */
    @Test
    fun aWriteThatComesDuringTheEraseWaitsForItsEnd() = runTest {
        for (waits in 0..3) {
            val phone = Phone()
            lived(phone)
            val app = App(phone)
            val erase = async { app.secrets.erase() }
            repeat(waits) { yield() }
            val write = async { app.secrets.put("late", "x") }
            runCurrent()
            erase.await()
            write.await()
            val after = App(phone).secrets.get("late")
            assertTrue(after == null || after == "x")
            app.vault.createIdentity()
            assertIs<KeyVaultResult.Present<IdentityKeys>>(App(phone).vault.identity())
        }
    }

    @Test
    fun theKeptNotesAreClearedWithTheirKey() = runTest {
        val phone = Phone()
        lived(phone)
        val app = App(phone)
        app.keep.put(NOTES, "notes")
        val copy = phone.files.getValue(SAVED_KEEP_FILE).toMap()
        app.keep.erase()
        assertNull(app.keep.get(NOTES))
        assertEquals(emptyList(), phone.opens(copy))
        assertIs<KeyVaultResult.Present<IdentityKeys>>(app.vault.identity(), "the other store is as it was")
    }

    /** KSafe throws for any other name, at the start of the app. */
    @Test
    fun theFilesHaveNamesThatKSafeTakesAndNoneIsTheStartOfAnother() {
        val files = listOf(SECRETS_FILE, SAVED_KEEP_FILE, DefaultDatabaseKeyStore.FILE)
        for (file in files) assertTrue(file.matches(Regex("[a-z][a-z0-9_]*")), file)
        for (one in files) for (other in files - one) assertTrue(
            !platformKeyName(one).startsWith(platformKeyPrefix(other)),
        )
    }

    private companion object {
        const val NOTES = "saved.keep.v1"
    }
}
