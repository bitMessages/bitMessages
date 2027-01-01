package com.yet1other.bit.di

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.call.CallsSwitch
import com.yet1other.bit.domain.device.AppPresence
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.settings.model.AppVersion
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.feature.chat.photos.PhotoCopies
import com.yet1other.bit.feature.chat.viewer.PhotoExport
import com.yet1other.bit.feature.tab.settings.AppLanguage
import com.yet1other.bit.feature.tab.settings.page.network.BackgroundWork
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.preferredLanguages

/** The graph of the Apple apps (iOS now, macOS when its target is added). */
@DependencyGraph(AppScope::class)
internal interface NativeAppGraph : AppGraph {

    /**
     * Cleaned once when the graph is made: a draft still there at launch was left by a kill or a crash mid-recording
     * (ADR-040), so it goes before anything can record.
     */
    val voiceDrafts: VoiceDrafts

    /** Cleaned with [voiceDrafts]: a copy still there was left in the middle of the encoding. */
    val photoCopies: PhotoCopies
    val photoExport: PhotoExport

    @Provides
    fun appVersion(): AppVersion =
        AppVersion(NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "")

    /** Not yet (ADR-059). */
    @Provides fun backgroundWork(): BackgroundWork = BackgroundWork(chosenByUser = false)

    /**
     * The app's page in Settings, the one [bluetooth] opens, has the language on it when the phone has two preferred
     * languages or more, or one was chosen for this app already.
     */
    @Provides
    fun appLanguage(bluetooth: BluetoothAccess): AppLanguage =
        object : AppLanguage {
            override val isChoosable: Boolean
                get() = NSLocale.preferredLanguages.size > 1 || chosenHere

            private val chosenHere: Boolean
                get() =
                    NSBundle.mainBundle.bundleIdentifier
                        ?.let { NSUserDefaults.standardUserDefaults.persistentDomainForName(it) }
                        ?.containsKey("AppleLanguages") == true

            override fun open() = bluetooth.openSettings()
        }

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides radio: BleRadio,
            @Provides bluetooth: BluetoothAccess,
            @Provides notifications: NotificationAccess,
            @Provides presence: AppPresence,
            @Provides database: DatabaseDriverFactory,
            @Provides secrets: SecretStore,
            @Provides wipe: WipeService,
            @Provides calls: CallsSwitch,
        ): NativeAppGraph
    }
}

/**
 * [radio], [bluetooth] and [notifications] are platform parts (CoreBluetooth and UserNotifications on iOS), [presence]
 * comes from the life cycle of the app. [radio], [database], [secrets] and [wipe] come from [AppRoot]: after an
 * emergency wipe it builds a new graph over the same store, a new radio generation and a new database gate.
 */
internal fun createNativeAppGraph(
    radio: BleRadio,
    bluetooth: BluetoothAccess,
    notifications: NotificationAccess,
    presence: AppPresence,
    database: DatabaseDriverFactory,
    secrets: SecretStore,
    wipe: WipeService,
    calls: CallsSwitch,
): AppGraph =
    createGraphFactory<NativeAppGraph.Factory>()
        .create(radio, bluetooth, notifications, presence, database, secrets, wipe, calls)
        .also {
            it.voiceDrafts.clean()
            it.photoCopies.clean()
            it.photoExport.clean()
        }
