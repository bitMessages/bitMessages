package com.yet1other.bit.wipe

/**
 * The marker as a file at [path]: created and synced to disk (fsync) by [WipeMarker.write], unlinked by
 * [WipeMarker.delete]. Its parent folder is created when missing.
 */
expect fun fileWipeMarker(path: String): WipeMarker
