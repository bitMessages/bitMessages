package com.yet1other.bit.vault

/** Secrets of this phone (architecture §2.3, ADR-005): the identity keys of ADR-018 and ADR-029. */
interface KeyVault {
    suspend fun identity(): KeyVaultResult<IdentityKeys>

    /** Only after [identity] returned [KeyVaultResult.Absent] and the database has no identity row (ADR-005). */
    suspend fun createIdentity(): KeyVaultResult<IdentityKeys>
}
