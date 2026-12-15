package com.yet1other.bit.di

import android.content.Context
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.androidDatabaseDriverFactory
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.settings.AppVersion
import com.yet1other.bit.transport.ble.androidBleRadio
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.androidSecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraphFactory

@DependencyGraph(AppScope::class)
internal interface AndroidAppGraph : AppGraph {

    /**
     * Cleaned once when the graph is made: a draft still there at launch was left by a kill or a crash
     * mid-recording (ADR-040), so it goes before anything can record.
     */
    val voiceDrafts: VoiceDrafts

    @Provides
    fun databaseDriverFactory(context: Context): DatabaseDriverFactory = androidDatabaseDriverFactory(context)

    @SingleIn(AppScope::class)
    @Provides
    fun bleRadio(context: Context): BleRadio = androidBleRadio(context)

    @SingleIn(AppScope::class)
    @Provides
    fun secretStore(context: Context): SecretStore = androidSecretStore(context)

    @Provides
    fun appVersion(context: Context): AppVersion =
        AppVersion(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty())

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: Context, @Provides bluetooth: BluetoothAccess): AndroidAppGraph
    }
}

/** [bluetooth] is the app's permission controller (it needs an Activity to ask). */
fun createAndroidAppGraph(context: Context, bluetooth: BluetoothAccess): AppGraph =
    createGraphFactory<AndroidAppGraph.Factory>().create(context.applicationContext, bluetooth)
        .also { it.voiceDrafts.clean() }
