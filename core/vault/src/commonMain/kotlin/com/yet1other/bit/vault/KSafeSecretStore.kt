package com.yet1other.bit.vault

import com.yet1other.bit.common.Log
import eu.anifantakis.lib.ksafe.KSafe
import kotlinx.coroutines.CancellationException

/**
 * [SecretStore] over one KSafe instance. `get()` (not `getDirect()`) so a locked key throws (ADR-005). [read] gives its second
 * argument for an entry it does not have, and [has] tells whether there is one.
 */
internal class KSafeSecretStore(
    private val read: suspend (String, String) -> String,
    private val has: (String) -> Boolean,
    private val write: suspend (String, String) -> Unit,
    private val remove: suspend (String) -> Unit = { write(it, "") },
) : SecretStore {

    constructor(ksafe: KSafe) : this(
        read = { key, default -> ksafe.get(key, default) },
        has = { ksafe.getKeyInfo(it) != null },
        write = { key, value -> ksafe.put(key, value) },
        remove = { ksafe.delete(it) },
    )

    /**
     * KSafe gives the default also for an entry it has and cannot open: damaged, or its key is gone, as on a new iPhone set up from
     * a backup (the file is in the backup, the key is not). That must not look like no entry. Once KSafe has proof that
     * the key is gone it removes the entry at a start, and from then on there is none.
     */
    override suspend fun get(key: String): String? = telling("read") {
        val value = read(key, NONE)
        check(value != NONE || !has(key)) { "the entry cannot be opened" }
        value.takeUnless { it == NONE }?.ifEmpty { null }
    }

    override suspend fun put(key: String, value: String) = telling("write") { write(key, value) }

    override suspend fun delete(key: String) = telling("delete") { remove(key) }

    private inline fun <T> telling(operation: String, call: () -> T): T = try {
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
    }
}

/**
 * Whether the key store can answer later, after an unlock. KSafe has no type for that, only its messages. On iOS they carry the
 * OSStatus: the phone was not unlocked since the start (-25308), or the keychain is not ready yet or refused for now (-25291, -25293). On
 * Android KSafe says "device is locked" for every Keystore fault that may pass, so there a passing fault looks like a lock.
 */
internal fun Exception.isLocked(): Boolean {
    val text = message ?: return false
    return "device is locked" in text || "transient Keychain failure" in text || osStatus(text) in LOCKED
}

/** What a log may say: kinds of exceptions and the number of the key store, never the message, which names entries. */
internal fun Exception.keyStoreCode(): String =
    listOfNotNull(this::class.simpleName, cause?.let { it::class.simpleName }, message?.let(::osStatus)).joinToString(" ")

/** "Keychain error -34018 …", "[osstatus=-25308]", "…, status: -34018". */
private fun osStatus(text: String): Int? = OS_STATUS.find(text)?.groupValues?.get(1)?.toIntOrNull()

private val OS_STATUS = Regex("""(?:error |status[=: ]+)(-\d{1,6})\b""", RegexOption.IGNORE_CASE)
private val LOCKED = setOf(-25308, -25291, -25293)

internal const val SECRETS_FILE = "secrets"
