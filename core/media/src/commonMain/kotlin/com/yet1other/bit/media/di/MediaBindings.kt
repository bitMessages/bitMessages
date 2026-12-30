package com.yet1other.bit.media.di

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.media.DefaultPhotoEncoder
import com.yet1other.bit.media.PictureReader
import com.yet1other.bit.media.file.DefaultFileStore
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.media.file.FileStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Photos and files (ADR-049). The picture codecs and the disk come from the platform containers (AndroidMediaBindings,
 * NativeMediaBindings).
 */
@ContributesTo(AppScope::class)
@BindingContainer
object MediaBindings {
    /** One per app: it encodes one picture at a time. */
    @SingleIn(AppScope::class)
    @Provides
    internal fun providePhotoEncoder(reader: PictureReader, dispatchers: AppDispatchers): PhotoEncoder =
        DefaultPhotoEncoder(reader, dispatchers.default)

    /** One per graph: its lock is what a wipe waits for. */
    @SingleIn(AppScope::class)
    @Provides
    internal fun provideFileStore(
        disk: FileDisk,
        random: RandomBytes,
        wall: WallClock,
        dispatchers: AppDispatchers,
    ): FileStore = DefaultFileStore(disk, random, wall, dispatchers.io)
}
