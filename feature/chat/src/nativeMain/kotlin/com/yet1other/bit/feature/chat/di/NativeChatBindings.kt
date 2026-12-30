package com.yet1other.bit.feature.chat.di

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.feature.chat.photos.NativePhotoCopies
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.NativePhotoExport
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

@ContributesTo(AppScope::class)
@BindingContainer
object NativeChatBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun providePhotoCopies(): PhotoCopies = NativePhotoCopies("${caches()}/${PhotoCopies.FOLDER}")

    @SingleIn(AppScope::class)
    @Provides
    fun providePhotoExport(dispatchers: AppDispatchers): PhotoExport =
        NativePhotoExport("${caches()}/${PhotoExport.FOLDER}", dispatchers)

    private fun caches() =
        NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
}
