package com.yet1other.bit.di

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.nativeDatabaseDriverFactory
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.settings.AppVersion
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.nativeSecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraphFactory
import platform.Foundation.NSBundle

/** The graph of the Apple apps (iOS now, macOS when its target is added). */
@DependencyGraph(AppScope::class)
internal interface NativeAppGraph : AppGraph {

    /**
     * Cleaned once when the graph is made: a draft still there at launch was left by a kill or a crash
     * mid-recording (ADR-040), so it goes before anything can record.
     */
    val voiceDrafts: VoiceDrafts

    @Provides
    fun databaseDriverFactory(): DatabaseDriverFactory = nativeDatabaseDriverFactory()

    @SingleIn(AppScope::class)
    @Provides
    fun secretStore(): SecretStore = nativeSecretStore()

    @Provides
    fun appVersion(): AppVersion =
        AppVersion(NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "")

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides radio: BleRadio, @Provides bluetooth: BluetoothAccess): NativeAppGraph
    }
}

/** [radio] and [bluetooth] are platform parts (CoreBluetooth on iOS). */
fun createNativeAppGraph(radio: BleRadio, bluetooth: BluetoothAccess): AppGraph =
    createGraphFactory<NativeAppGraph.Factory>().create(radio, bluetooth)
        .also { it.voiceDrafts.clean() }
