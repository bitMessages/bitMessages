package com.yet1other.bit.feature.chat.di

import android.content.Context
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.feature.chat.photos.AndroidPhotoCopies
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.AndroidPhotoExport
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File

@ContributesTo(AppScope::class)
@BindingContainer
object AndroidChatBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun providePhotoCopies(context: Context, wall: WallClock): PhotoCopies =
        AndroidPhotoCopies(File(context.cacheDir, PhotoCopies.FOLDER), wall)

    @SingleIn(AppScope::class)
    @Provides
    fun providePhotoExport(context: Context, dispatchers: AppDispatchers): PhotoExport =
        AndroidPhotoExport(context.contentResolver, File(context.cacheDir, PhotoExport.FOLDER), dispatchers)
}
