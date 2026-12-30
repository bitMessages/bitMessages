package com.yet1other.bit.vault

import android.content.Context
import eu.anifantakis.lib.ksafe.KSafe
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * For app/androidApp/check-minified.sh, on an emulator: an erase over the real Keystore, in two stores of its own,
 * never those of the app. It says what is wrong, or null. All in one process, where KSafe may still have a deleted key
 * in memory, so it looks for the keys themselves in the Keystore. No other code calls it, so R8 takes it out of the
 * app.
 */
suspend fun checkErase(context: Context): String? {
    fun open(file: String) =
        DefaultErasableSecretStore(file, KSafe(context.applicationContext, fileName = file), KeystoreKeys(file))
    val erased = open(ERASED)
    val other = open(OTHER)
    try {
        other.put(ENTRY, "other")
        for (round in listOf("first", "second")) {
            erased.put(ENTRY, round)
            if (!KeystoreKeys(ERASED).exists()) return "$round: no key in the Keystore under the name we look for"
            if (open(ERASED).get(ENTRY) != round) return "$round: not read by a new store"
            val closed = close(ERASED)
            if (!opens(ERASED, closed)) return "$round: the check itself is wrong"
            erased.erase()
            // KSafe may make its next key at any time, so that there is none proves nothing. The one from before must
            // be gone.
            if (opens(ERASED, closed)) return "$round: the key is left"
            if (erased.get(ENTRY) != null || open(ERASED).get(ENTRY) != null) return "$round: the entry is left"
            if (open(OTHER).get(ENTRY) != "other") return "$round: the other store went too"
        }
        // KSafe makes its keys by itself soon after a store is opened, and a wipe that goes on at the start of the app
        // comes at the same time.
        repeat(10) {
            val opened = open(ERASED)
            opened.erase()
            opened.put(ENTRY, "$it")
            if (open(ERASED).get(ENTRY) != "$it")
                return "an entry stored after an early erase is not read by a new store"
        }
        return null
    } finally {
        erased.erase()
        other.erase()
    }
}

private fun platformKey(file: String): SecretKey? =
    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(platformKeyName(file), null) as SecretKey?

private const val CIPHER = "AES/GCM/NoPadding"

/** Something that only the present platform key of [file] opens: the nonce and the closed text. */
private fun close(file: String): Pair<ByteArray, ByteArray> =
    Cipher.getInstance(CIPHER).run {
        init(Cipher.ENCRYPT_MODE, platformKey(file))
        iv to doFinal(ByteArray(32))
    }

private fun opens(file: String, closed: Pair<ByteArray, ByteArray>): Boolean {
    val key = platformKey(file) ?: return false
    return try {
        Cipher.getInstance(CIPHER).run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, closed.first))
            doFinal(closed.second)
        }
        true
    } catch (_: AEADBadTagException) {
        false
    }
}

private const val ERASED = "erase_check"
private const val OTHER = "erase_check_other"
private const val ENTRY = "entry"
