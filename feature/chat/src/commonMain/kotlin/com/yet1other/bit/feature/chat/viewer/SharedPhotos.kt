package com.yet1other.bit.feature.chat.viewer

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.feature.chat.share.CopyTimer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * The readable photos made for the system's share sheet. They belong to the app process: a viewer that closes in the
 * middle leaves none behind.
 */
@SingleIn(AppScope::class)
@Inject
internal class SharedPhotos(
    private val export: PhotoExport,
    private val timer: CopyTimer,
    dispatchers: AppDispatchers,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    /** The path of a copy, deleted in [CopyTimer.LIFE_MS] at the latest. Null when it could not be written. */
    suspend fun copy(jpeg: ByteArray): String? =
        scope.async { export.copy(jpeg)?.also { path -> timer.start { export.delete(path) } } }.await()

    /** The system says that it is done with [path]. */
    fun delete(path: String) = export.delete(path)
}
