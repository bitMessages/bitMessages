package com.yet1other.bit.media.di

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.media.NativePictureReader
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.media.space.appBytesFree
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs and the free space of Apple. */
@ContributesTo(AppScope::class)
@BindingContainer
object NativeMediaBindings {
    @Provides
    internal fun providePictureReader(): PictureReader = NativePictureReader()

    @Provides
    internal fun provideFreeSpace(dispatchers: AppDispatchers): FreeSpace = FreeSpace(dispatchers.io, ::appBytesFree)
}
