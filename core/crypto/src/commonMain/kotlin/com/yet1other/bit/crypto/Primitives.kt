package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.CryptographyProvider

/** The platform provider: JDK + BouncyCastle on Android, CryptoKit on Apple (ADR-004). */
internal expect val platformProvider: CryptographyProvider

/**
 * PBKDF2-HMAC-SHA512 (RFC 8018), its first block of 64 bytes. Not the library's: on Android it takes the password as
 * UTF-8 text only, and CryptoKit has none.
 */
internal expect fun pbkdf2Sha512(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray
