package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.providers.cryptokit.CryptoKit

/** CryptoKit: the Apple provider with X25519, Ed25519 and ChaCha20-Poly1305 (ADR-004). */
internal actual val platformProvider: CryptographyProvider
    get() = CryptographyProvider.CryptoKit
