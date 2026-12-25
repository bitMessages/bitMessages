package com.yet1other.bit.di

import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import com.yet1other.bit.feature.chat.viewer.SaveResult
import com.yet1other.bit.media.space.FreeSpace
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.Dispatchers

/**
 * What photos need, in place of the Android parts: a graph built on the JVM has no Context and no picture codecs. It excludes
 * AndroidChatBindings, AndroidMediaBindings and MediaBindings and extends this: no photo can be read, and there is room enough.
 */
internal interface HostPhotos {
    @Provides
    fun photoCopies(): PhotoCopies = object : PhotoCopies {
        override fun newPath(): String = error("no photo is picked here")
        override fun delete(path: String) = Unit
        override fun clean() = Unit
    }

    @Provides
    fun photoExport(): PhotoExport = object : PhotoExport {
        override suspend fun save(jpeg: ByteArray): SaveResult = SaveResult.Failed
        override suspend fun copy(jpeg: ByteArray): String? = null
        override fun delete(path: String) = Unit
        override fun clean() = Unit
    }

    @Provides
    fun photoEncoder(): PhotoEncoder = object : PhotoEncoder {
        override suspend fun encode(path: String): PhotoResult = PhotoResult.Unreadable
    }

    @Provides
    fun freeSpace(): FreeSpace = FreeSpace(Dispatchers.Default) { Long.MAX_VALUE }
}
