package com.yet1other.bit.di

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.nativeDatabaseDriverFactory
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.settings.AppVersion
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import platform.Foundation.NSBundle

/** The graph of the Apple apps (iOS now, macOS when its target is added). */
@DependencyGraph(AppScope::class)
internal interface NativeAppGraph : AppGraph {

    @Provides
    fun databaseDriverFactory(): DatabaseDriverFactory = nativeDatabaseDriverFactory()

    @Provides
    fun appVersion(): AppVersion =
        AppVersion(NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "")

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides radio: BleRadio,
            @Provides bluetooth: BluetoothAccess,
            @Provides secrets: SecretStore,
            @Provides wipe: WipeService,
        ): NativeAppGraph
    }
}

/**
 * [radio] and [bluetooth] are platform parts (CoreBluetooth on iOS). [radio], [secrets] and [wipe] outlive the graph:
 * after an emergency wipe [AppRoot] builds a new graph over the same store and a new radio generation.
 */
internal fun createNativeAppGraph(radio: BleRadio, bluetooth: BluetoothAccess, secrets: SecretStore, wipe: WipeService): AppGraph =
    createGraphFactory<NativeAppGraph.Factory>().create(radio, bluetooth, secrets, wipe)
