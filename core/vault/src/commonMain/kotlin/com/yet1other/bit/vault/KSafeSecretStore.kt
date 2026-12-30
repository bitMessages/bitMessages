package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * [SecretStore] over one KSafe instance. `get()` (not `getDirect()`) so a locked key throws (ADR-005). [read] gives its
 * second argument for an entry it does not have, and [has] tells whether there is one.
 */
internal class KSafeSecretStore(
    private val read: suspend (String, String) -> String,
    private val has: (String) -> Boolean,
    private val write: suspend (String, String) -> Unit,
    private val remove: suspend (String) -> Unit = { write(it, "") },
    private val pause: suspend () -> Unit = { delay(PAUSE_MS) },
) : SecretStore {

    constructor(
        ksafe: KSafe,
    ) : this(
        read = { key, default -> ksafe.get(key, default) },
        has = { ksafe.getKeyInfo(it) != null },
        write = { key, value -> ksafe.put(key, value) },
        remove = { ksafe.delete(it) },
    )

    /**
     * KSafe gives the default also for an entry it has and cannot open: damaged, or its key is gone, as on a new iPhone
     * set up from a backup (the file is in the backup, the key is not). That must not look like no entry. Once KSafe
     * has proof that the key is gone it removes the entry at a start, and from then on there is none.
     *
     * One such answer is no proof: KSafe tells a passing fault only by the text of its message, and a busy Keystore on
     * Android can fail without one. So the entry is read again, which decrypts it anew, and is called damaged when it
     * stays closed. That takes two seconds.
     */
    override suspend fun get(key: String): String? = telling("read") { opened(key) }

    private suspend fun opened(key: String): String? {
        repeat(TRIES) { tried ->
            if (tried > 0) pause()
            val value = read(key, NONE)
            if (value != NONE) return value.ifEmpty { null }
            // Was it there at the try before, KSafe has removed it since then, as one without a key: not the same as
            // none.
            if (tried == 0 && !has(key)) return null
        }
        throw SecretDamagedException()
    }

    override suspend fun put(key: String, value: String) = telling("write") { write(key, value) }

    override suspend fun delete(key: String) = telling("delete") { remove(key) }

    private inline fun <T> telling(operation: String, call: () -> T): T =
        try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$operation failed: ${e.keyStoreCode()}")
            throw if (e.isLocked()) SecretsLockedException(e) else e
        }

    private companion object {
        const val TAG = "Vault"

        /** Never a stored value: those are hex or empty. */
        const val NONE = "\u0000none"

        /** Three reads in two seconds. */
        const val TRIES = 3
        const val PAUSE_MS = 1_000L
    }
}

/**
 * Whether the key store can answer later, after an unlock. KSafe has no type for that, only its messages. On iOS they
 * carry the OSStatus: the phone was not unlocked since the start (-25308), or the keychain is not ready yet or refused
 * for now (-25291, -25293). On Android KSafe says "device is locked" for every Keystore fault that may pass, so there a
 * passing fault looks like a lock.
 */
internal fun Exception.isLocked(): Boolean {
    val text = message ?: return false
    return "device is locked" in text || "transient Keychain failure" in text || osStatus(text) in LOCKED
}

/** What a log may say: kinds of exceptions and the number of the key store, never the message, which names entries. */
internal fun Exception.keyStoreCode(): String =
    listOfNotNull(this::class.simpleName, cause?.let { it::class.simpleName }, message?.let(::osStatus))
        .joinToString(" ")

/** "Keychain error -34018 …", "[osstatus=-25308]", "…, status: -34018". */
private fun osStatus(text: String): Int? = OS_STATUS.find(text)?.groupValues?.get(1)?.toIntOrNull()

private val OS_STATUS = Regex("""(?:error |status[=: ]+)(-\d{1,6})\b""", RegexOption.IGNORE_CASE)
private val LOCKED = setOf(-25308, -25291, -25293)
