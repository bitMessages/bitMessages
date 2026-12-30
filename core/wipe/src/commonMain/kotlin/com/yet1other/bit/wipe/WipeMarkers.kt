package com.yet1other.bit.wipe

/**
 * The marker as a file at [path]: created and synced to disk by [WipeMarker.write], unlinked by [WipeMarker.delete].
 * Its parent folder is created when missing.
 *
 * The folder is synced too, after both: a file's own sync does not promise its name in the folder. That is best effort,
 * since a device may refuse to open a folder, and a wipe that goes on is worth more than a marker sure to survive a
 * power loss. After the delete it matters as well: a marker that came back would wipe the identity made since then.
 *
 * It is one byte, written in place, so it is never half of the old and half of the new. [THIS_WIPE] is also what the
 * versions before the second value wrote.
 */
expect fun fileWipeMarker(path: String): WipeMarker

internal const val THIS_WIPE = 1
internal const val EARLIER_LEFT = 2

internal fun earlierLeft(byte: Int): Boolean? =
    when (byte) {
        THIS_WIPE -> false
        EARLIER_LEFT -> true
        else -> null
    }
