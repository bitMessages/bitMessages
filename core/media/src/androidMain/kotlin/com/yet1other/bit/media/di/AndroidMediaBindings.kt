package com.yet1other.bit.media.di

import android.content.Context
import android.os.Environment
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.media.AndroidPictureReader
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.file.AndroidFileDisk
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.space.FreeSpace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs and the free space of Android. */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AndroidMediaBindings {
    @Binds internal abstract val AndroidPictureReader.bindPictureReader: PictureReader

    companion object {
        /** Of the volume every app keeps its data on. */
        @Provides
        internal fun provideFreeSpace(dispatchers: AppDispatchers): FreeSpace =
            FreeSpace(dispatchers.io) { Environment.getDataDirectory().usableSpace }
    }
}

/**
 * The disk of Android. By itself: a graph of a host test has no [Context], leaves this out and brings its own
 * [FileDisk].
 */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AndroidFileBindings {
    @Binds internal abstract val AndroidFileDisk.bindFileDisk: FileDisk
}
