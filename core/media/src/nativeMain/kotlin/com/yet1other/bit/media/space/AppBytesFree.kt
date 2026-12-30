package com.yet1other.bit.media.space

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSNumber

/** Free on the volume of the app's own folders, asked for at its home, which always exists. */
@OptIn(ExperimentalForeignApi::class)
internal fun appBytesFree(): Long {
    val free =
        NSFileManager.defaultManager
            .attributesOfFileSystemForPath(NSHomeDirectory(), error = null)
            ?.get(NSFileSystemFreeSize) as? NSNumber
    return checkNotNull(free) { "the volume did not tell" }.longLongValue
}
