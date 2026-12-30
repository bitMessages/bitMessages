package com.yet1other.bit.media.di

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.media.NativePictureReader
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.NativeFileDisk
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.media.space.appBytesFree
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs, the disk and the free space of Apple. */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class NativeMediaBindings {
    @Binds internal abstract val NativePictureReader.bindPictureReader: PictureReader

    @Binds internal abstract val NativeFileDisk.bindFileDisk: FileDisk

    companion object {
        @Provides
        internal fun provideFreeSpace(dispatchers: AppDispatchers): FreeSpace =
            FreeSpace(dispatchers.io, ::appBytesFree)
    }
}
