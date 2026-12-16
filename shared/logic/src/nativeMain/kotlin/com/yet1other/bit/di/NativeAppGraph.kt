package com.yet1other.bit.di

import com.yet1other.bit.assistant.AppleModelBridge
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.domain.audio.VoiceDrafts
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

    /**
     * Cleaned once when the graph is made: a draft still there at launch was left by a kill or a crash
     * mid-recording (ADR-040), so it goes before anything can record.
     */
    val voiceDrafts: VoiceDrafts

    @Provides
    fun appVersion(): AppVersion =
        AppVersion(NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "")

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides radio: BleRadio,
            @Provides bluetooth: BluetoothAccess,
            @Provides database: DatabaseDriverFactory,
            @Provides secrets: SecretStore,
            @Provides wipe: WipeService,
            @Provides assistant: AppleModelBridge,
        ): NativeAppGraph
    }
}

/**
 * [radio] and [bluetooth] are platform parts (CoreBluetooth on iOS). [radio], [database], [secrets] and [wipe] come
 * from [AppRoot]: after an emergency wipe it builds a new graph over the same store, a new radio generation and a new
 * database gate. [assistant] is the app's Swift bridge to Apple Foundation Models (ADR-051), the same one for every
 * graph.
 */
internal fun createNativeAppGraph(
    radio: BleRadio,
    bluetooth: BluetoothAccess,
    database: DatabaseDriverFactory,
    secrets: SecretStore,
    wipe: WipeService,
    assistant: AppleModelBridge,
): AppGraph =
    createGraphFactory<NativeAppGraph.Factory>().create(radio, bluetooth, database, secrets, wipe, assistant)
        .also { it.voiceDrafts.clean() }
