package com.yet1other.bit.media.di

import android.content.Context
import com.yet1other.bit.media.file.AndroidFileDisk
import com.yet1other.bit.media.file.FileDisk
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

/**
 * The disk of Android. By itself: a graph of a host test has no [Context], leaves this out and brings its own
 * [FileDisk].
 */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AndroidFileBindings {
    @Binds internal abstract val AndroidFileDisk.bindFileDisk: FileDisk
}
