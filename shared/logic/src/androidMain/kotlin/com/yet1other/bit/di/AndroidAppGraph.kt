package com.yet1other.bit.di

import android.content.Context
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.androidDatabaseDriverFactory
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.settings.AppVersion
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory

@DependencyGraph(AppScope::class)
internal interface AndroidAppGraph : AppGraph {

    @Provides
    fun databaseDriverFactory(context: Context): DatabaseDriverFactory = androidDatabaseDriverFactory(context)

    @Provides
    fun appVersion(context: Context): AppVersion =
        AppVersion(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides context: Context,
            @Provides bluetooth: BluetoothAccess,
            @Provides radio: BleRadio,
            @Provides secrets: SecretStore,
            @Provides wipe: WipeService,
        ): AndroidAppGraph
    }
}

/**
 * [bluetooth] is the app's permission controller (it needs an Activity to ask). [radio], [secrets] and [wipe] are
 * made before the graph, so the emergency wipe can reach them at launch and switch the radio off (AndroidWipe).
 */
internal fun createAndroidAppGraph(
    context: Context,
    bluetooth: BluetoothAccess,
    radio: BleRadio,
    secrets: SecretStore,
    wipe: WipeService,
): AppGraph = createGraphFactory<AndroidAppGraph.Factory>().create(context.applicationContext, bluetooth, radio, secrets, wipe)
