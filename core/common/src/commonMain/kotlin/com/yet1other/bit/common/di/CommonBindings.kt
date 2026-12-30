package com.yet1other.bit.common.di

import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.common.state.WallClock
import dev.whyoleg.cryptography.random.CryptographyRandom
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@ContributesTo(AppScope::class)
@BindingContainer
object CommonBindings {
    @SingleIn(AppScope::class) @Provides fun provideStoreFactory(): StoreFactory = DefaultStoreFactory()

    @SingleIn(AppScope::class) @Provides fun provideAppDispatchers(): AppDispatchers = AppDispatchers()

    @Provides fun provideMonotonicClock(): MonotonicClock = SystemClocks.monotonic

    @Provides fun provideWallClock(): WallClock = SystemClocks.wall

    /**
     * Every random byte of the app: keys, nonces, message ids, packet ids, link nonces. The platform CSPRNG
     * (SecureRandom on Android, SecRandomCopyBytes on Apple) through cryptography-kotlin. The stdlib Random is banned
     * in production code (`checkNoKotlinRandom`).
     */
    @Provides fun provideRandomBytes(): RandomBytes = RandomBytes { size -> CryptographyRandom.nextBytes(size) }
}
