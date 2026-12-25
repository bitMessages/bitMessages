package com.yet1other.bit.di

import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import dev.zacsweers.metro.Provides

/**
 * What picking photos needs, in place of the Android parts: a graph built on the JVM has no Context and no picture codecs. It excludes
 * AndroidChatBindings, AndroidMediaBindings and MediaBindings and extends this: no photo can be read.
 */
internal interface HostPhotos {
    @Provides
    fun photoCopies(): PhotoCopies = object : PhotoCopies {
        override fun newPath(): String = error("no photo is picked here")
        override fun delete(path: String) = Unit
        override fun clean() = Unit
    }

    @Provides
    fun photoEncoder(): PhotoEncoder = object : PhotoEncoder {
        override suspend fun encode(path: String): PhotoResult = PhotoResult.Unreadable
    }
}
