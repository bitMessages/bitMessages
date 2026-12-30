package com.yet1other.bit.di

import com.yet1other.bit.common.di.CommonBindings
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import com.yet1other.bit.feature.chat.viewer.SaveResult
import com.yet1other.bit.media.file.DefaultFileStore
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.space.FreeSpace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers

/**
 * What photos and files need, in place of the Android parts: a graph built on the JVM has no Context and no picture
 * codecs. It excludes AndroidChatBindings, AndroidMediaBindings, AndroidFileBindings and MediaBindings and extends
 * this: no photo can be read, there is room enough, and the files are on the graph's own [FileDisk].
 */
internal interface HostPhotos {
    @Provides
    fun photoCopies(): PhotoCopies =
        object : PhotoCopies {
            override fun newPath(): String = error("no photo is picked here")

            override fun delete(path: String) = Unit

            override fun clean() = Unit
        }

    @Provides
    fun photoExport(): PhotoExport =
        object : PhotoExport {
            override suspend fun save(jpeg: ByteArray): SaveResult = SaveResult.Failed

            override suspend fun copy(jpeg: ByteArray): String? = null

            override fun delete(path: String) = Unit

            override fun clean() = Unit
        }

    @Provides
    fun photoEncoder(): PhotoEncoder =
        object : PhotoEncoder {
            override suspend fun encode(path: String): PhotoResult = PhotoResult.Unreadable
        }

    @Provides fun freeSpace(): FreeSpace = FreeSpace(Dispatchers.Default) { Long.MAX_VALUE }

    /** The real one, as MediaBindings makes it. */
    @SingleIn(AppScope::class)
    @Provides
    fun fileStore(disk: FileDisk): FileStore =
        DefaultFileStore(disk, CommonBindings.provideRandomBytes(), SystemClocks.wall, Dispatchers.IO)
}
