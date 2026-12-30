package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.providers.jdk.JDK

/** The JDK provider; cryptography-provider-jdk-bc makes BouncyCastle its default security provider. */
internal actual val platformProvider: CryptographyProvider
    get() = CryptographyProvider.JDK
