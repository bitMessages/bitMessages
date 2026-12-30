# AboutLibraries config: license texts and additions for the Licenses page

`./gradlew :sharedUI:exportLibraryDefinitions` (offline) writes
`core/resources/src/commonMain/composeResources/files/aboutlibraries.json` from every library `:sharedUI` resolves,
with what is here:

- `licenses/<key>.json`: every license and NOTICE text, keyed as the libraries refer to them. The export runs
  offline, so a license without a file here has no text, and `LibrariesTest` fails on a library left without one.
  A text for a project with its own copyright line (QRose's MIT, Protocol Buffers' BSD) has its own key.
- `libraries/<artifact>.json`: what a POM does not say. For a Maven library (same `uniqueId`) it adds licenses and
  a description: the Apache NOTICE files, and the third-party code built into Skiko and the Kotlin runtime. An
  entry whose `uniqueId` starts with `bitmessage:` is code or data that ships without a Maven artifact.

Run the export after a dependency change and commit the JSON with it. The texts were copied from each project's
own repository or published artifact, never typed from memory:

- **Kotlin standard library and Kotlin/Native runtime**: JetBrains/kotlin v2.5.0: license/NOTICE.txt, license/README.md, license/third_party/, kotlin-native/licenses/third_party/
- **kotlinx.coroutines**: Kotlin/kotlinx.coroutines 1.11.0: LICENSE.txt, license/NOTICE.txt
- **kotlinx.serialization**: Kotlin/kotlinx.serialization v1.13.0 and v1.7.3 (the same NOTICE): license/NOTICE.txt
- **kotlinx-datetime**: Kotlin/kotlinx-datetime v0.8.0: LICENSE.txt, license/thirdparty/threetenbp_license.txt
- **kotlinx-io**: Kotlin/kotlinx-io 0.9.3: LICENSE, NOTICE
- **kotlinx.atomicfu**: Kotlin/kotlinx-atomicfu 0.32.1: LICENSE.txt, license/NOTICE.txt
- **JetBrains Java Annotations**: JetBrains/java-annotations 23.0.0: LICENSE.txt
- **AndroidX (Jetpack) libraries**: The META-INF/LICENSE.txt in the androidx.lifecycle jars (Apache-2.0); the POM of every AndroidX artifact names Apache-2.0. No AndroidX jar ships a NOTICE file.
- **Compose Multiplatform and the JetBrains AndroidX forks**: JetBrains/compose-multiplatform v1.13.0: LICENSE.txt. The libraries are built from JetBrains/compose-multiplatform-core, a fork of AndroidX.
- **Navigation suite scaffold (copied into BitMessage and modified)**: The file header of shared/ui/.../ui/common/AppNavigationSuiteScaffold.kt
- **Material Symbols and Material Icons**: google/material-design-icons at 10ecc14: LICENSE
- **Skiko**: JetBrains/skiko v0.156.1: LICENSE, NOTICE. The libraries below are linked into the iOS skiko klib (skiko-iosarm64 0.156.1, built from JetBrains/skia m156-6416302ae5; commits from its DEPS file).
- **Haze**: chrisbanes/haze 2.2.0: LICENSE
- **QRose**: alexzhirkevich/qrose 1.3.1: LICENSE
- **Noto animated emoji**: https://googlefonts.github.io/noto-emoji-animation/ names CC BY 4.0; the text is https://creativecommons.org/licenses/by/4.0/legalcode.txt
- **Decompose**: arkivanov/Decompose 3.7.0: LICENSE
- **Essenty**: arkivanov/Essenty 2.7.1: LICENSE
- **MVIKotlin**: arkivanov/MVIKotlin 4.4.0: LICENSE
- **Metro**: ZacSweers/metro 1.6.1: LICENSE.txt
- **SQLDelight**: sqldelight/sqldelight 2.4.1: LICENSE.txt
- **SQLCipher**: sqlcipher/sqlcipher v4.22.0: LICENSE.md, the copy beside its source in core/database/src/nativeInterop/sqlcipher. Android gets it as net.zetetic:sqlcipher-android, iOS from that source. The POM gives the license no name, so its key is a hash of the link.
- **SQLiter**: touchlab/SQLiter 1.3.3: sqliter-driver/LICENSE.txt
- **Stately**: touchlab/Stately 2.1.0: LICENSE.txt
- **Okio**: square/okio 3.9.1: LICENSE.txt (Compottie lifts the resolved version to 3.18.2, same Apache-2.0 text)
- **KSafe**: ioannisa/KSafe (main branch; 3.3.2 has no tag): LICENSE
- **Protocol Buffers (repackaged in androidx.datastore)**: protocolbuffers/protobuf (main branch): LICENSE; the artifact's POM names BSD-3-Clause
- **Guava ListenableFuture**: google/guava (master branch): LICENSE; the POM's parent guava-parent names Apache-2.0
- **JSpecify**: jspecify/jspecify v1.0.0: LICENSE
- **Kermit**: touchlab/Kermit 2.2.1: LICENSE.txt
- **cryptography-kotlin**: whyoleg/cryptography-kotlin 0.6.0: LICENSE
- **Bouncy Castle**: bcgit/bc-java r1rv83 (1.83): LICENSE.md
- **Blue Falcon**: Reedyuk/blue-falcon 3.8.2: LICENSE
- **Unicode emoji data (reaction emoji tables)**: https://www.unicode.org/license.txt
- **Compottie**: alexzhirkevich/compottie 2.4.0: LICENSE
- **Keight (Compottie's JavaScript engine)**: alexzhirkevich/keight 0.0.07: LICENSE

zlib: the text is from madler/zlib v1.3. The header of Chromium's copy, which Skia pins, is still to be checked (the lead's review of PR #25).
