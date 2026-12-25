package com.yet1other.bit.media.di

import android.content.Context
import com.yet1other.bit.media.AndroidPictureReader
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.file.AndroidFileDisk
import com.yet1other.bit.media.file.FileDisk
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs and the disk of Android. */
@ContributesTo(AppScope::class)
@BindingContainer
object AndroidMediaBindings {
    @Provides
    internal fun providePictureReader(): PictureReader = AndroidPictureReader()

    @Provides
    internal fun provideFileDisk(context: Context): FileDisk = AndroidFileDisk(context)
}
