package com.yet1other.bit.wipe

/**
 * The marker as a file at [path]: created and synced to disk by [WipeMarker.write], unlinked by [WipeMarker.delete].
 * Its parent folder is created when missing.
 *
 * The folder is synced too, after both: a file's own sync does not promise its name in the folder. That is best effort,
 * since a device may refuse to open a folder, and a wipe that goes on is worth more than a marker sure to survive a
 * power loss. After the delete it matters as well: a marker that came back would wipe the identity made since then.
 */
expect fun fileWipeMarker(path: String): WipeMarker
