package com.yet1other.bit.vault.di

import com.yet1other.bit.vault.DefaultGroupKeyStore
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The platform graphs provide [SecretStore] (KSafe with a Context on Android). */
@ContributesTo(AppScope::class)
@BindingContainer
object VaultBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun provideKeyVault(store: SecretStore): KeyVault = DefaultKeyVault(store)

    @SingleIn(AppScope::class)
    @Provides
    fun provideGroupKeyStore(store: SecretStore): GroupKeyStore = DefaultGroupKeyStore(store)
}
