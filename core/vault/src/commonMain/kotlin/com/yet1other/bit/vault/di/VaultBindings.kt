package com.yet1other.bit.vault.di

import com.yet1other.bit.vault.DefaultGroupKeyStore
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

/** The platform graphs provide [SecretStore] (KSafe with a Context on Android). */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class VaultBindings {
    @Binds internal abstract val DefaultKeyVault.bindKeyVault: KeyVault

    @Binds internal abstract val DefaultGroupKeyStore.bindGroupKeyStore: GroupKeyStore
}
