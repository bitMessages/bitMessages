package com.yet1other.bit.media.di

import com.yet1other.bit.media.NativePictureReader
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.NativeFileDisk
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs and the disk of Apple. */
@ContributesTo(AppScope::class)
@BindingContainer
object NativeMediaBindings {
    @Provides
    internal fun providePictureReader(): PictureReader = NativePictureReader()

    @Provides
    internal fun provideFileDisk(): FileDisk = NativeFileDisk()
}
