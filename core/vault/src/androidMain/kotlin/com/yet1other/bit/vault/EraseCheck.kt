package com.yet1other.bit.vault

import android.content.Context
import eu.anifantakis.lib.ksafe.KSafe

/**
 * For app/androidApp/check-minified.sh, on an emulator: an erase over the real Keystore, in two stores of its own, never those of the app. It says what is
 * wrong, or null. All in one process, where KSafe may still have a deleted key in memory, so it looks for the keys themselves in the Keystore. No other code calls it, so R8 takes it out of the app.
 */
suspend fun checkErase(context: Context): String? {
    fun open(file: String) = DefaultErasableSecretStore(file, KSafe(context.applicationContext, fileName = file), KeystoreKeys(file))
    val erased = open(ERASED)
    val other = open(OTHER)
    try {
        other.put(ENTRY, "other")
        for (round in listOf("first", "second")) {
            erased.put(ENTRY, round)
            if (!KeystoreKeys(ERASED).exists()) return "$round: no key in the Keystore under the name we look for"
            if (open(ERASED).get(ENTRY) != round) return "$round: not read by a new store"
            erased.erase()
            if (KeystoreKeys(ERASED).exists()) return "$round: the key is left"
            if (erased.get(ENTRY) != null || open(ERASED).get(ENTRY) != null) return "$round: the entry is left"
            if (open(OTHER).get(ENTRY) != "other") return "$round: the other store went too"
        }
        // KSafe makes its keys by itself soon after a store is opened, and a wipe that goes on at the start of the app comes at the same time.
        repeat(10) {
            val opened = open(ERASED)
            opened.erase()
            opened.put(ENTRY, "$it")
            if (open(ERASED).get(ENTRY) != "$it") return "an entry stored after an early erase is not read by a new store"
        }
        return null
    } finally {
        erased.erase()
        other.erase()
    }
}

private const val ERASED = "erase_check"
private const val OTHER = "erase_check_other"
private const val ENTRY = "entry"
