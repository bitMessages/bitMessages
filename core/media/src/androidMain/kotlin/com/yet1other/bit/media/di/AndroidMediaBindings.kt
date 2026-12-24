package com.yet1other.bit.media.di

import com.yet1other.bit.media.AndroidPictureReader
import com.yet1other.bit.media.PictureReader
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The picture codecs of Android. */
@ContributesTo(AppScope::class)
@BindingContainer
object AndroidMediaBindings {
    @Provides
    internal fun providePictureReader(): PictureReader = AndroidPictureReader()
}
