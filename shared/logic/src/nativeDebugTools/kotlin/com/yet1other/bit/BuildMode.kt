package com.yet1other.bit

import com.yet1other.bit.debugtools.DebugTools
import com.yet1other.bit.di.AppGraph
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile

/** Xcode Debug (-Pbitmessage.debugTools=true): the debug deep links of the device tests. */
internal object BuildMode {
    /** Calls stay out of the releases until they passed on phones. */
    const val CALLS = true

    const val LINKS_FROM_OUTSIDE = true

    fun debugLinks(graph: AppGraph): ((String) -> Unit) =
        DebugTools(
            graph.messaging,
            graph::diagnostics,
            ::writeReport,
            mark = graph::debugMark,
            dropLinks = graph::debugDropLinks,
            forceStuckReopen = graph::debugForceStuckReopen,
        )::handle

    /** Application Support/diagnostics.txt, read by `devicectl device copy from` in the device tests. */
    @OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
    private fun writeReport(text: String) {
        val dir =
            NSFileManager.defaultManager
                .URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask)
                .firstOrNull()
                ?.let { (it as platform.Foundation.NSURL).path } ?: return
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        NSString.create(string = text).writeToFile("$dir/diagnostics.txt", true, NSUTF8StringEncoding, null)
    }
}
