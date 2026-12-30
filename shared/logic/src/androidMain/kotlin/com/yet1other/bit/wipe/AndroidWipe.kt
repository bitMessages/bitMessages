package com.yet1other.bit.wipe

import android.content.Context
import com.yet1other.bit.common.di.CommonBindings
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.media.file.AndroidFileDisk
import com.yet1other.bit.transport.DefaultPowerProfiles
import com.yet1other.bit.transport.ble.androidBleRadio
import com.yet1other.bit.vault.DatabaseKeyStore
import com.yet1other.bit.vault.ErasableSecretStore
import com.yet1other.bit.vault.androidDatabaseKeyStore
import com.yet1other.bit.vault.androidSavedKeepStore
import com.yet1other.bit.vault.androidSecretStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob

/**
 * The parts of the Android app that live outside the graph so the wipe can reach them: the secret store, the key of the
 * database, the radio and database switches, what a wipe keeps of Saved messages, the voice-note stop, the files of the
 * chats, and the wipe service. One per process.
 *
 * [restart] runs after a finished wipe: the process starts again on C1 (the old graph, its runtime and its cached
 * identity end with it). [stopMeshService] is the foreground service's stop; both run on the main thread.
 */
internal class AndroidWipe(context: Context, stopMeshService: () -> Unit, restart: () -> Unit) {
    val secrets: ErasableSecretStore = androidSecretStore(context)
    val databaseKeys: DatabaseKeyStore = androidDatabaseKeyStore(context, CommonBindings.provideRandomBytes())

    /** What the launch and the wipe ask of [databaseKeys]. */
    val keyCalls = StoreCalls()

    /** Outside the radio's generations, so the app's state stays known after a resumed wipe. */
    val powerProfiles = DefaultPowerProfiles()
    val radio =
        RadioSwitch({ androidBleRadio(context, powerProfiles) }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
    val database = DatabaseSwitch()
    private val marker = fileWipeMarker(File(context.noBackupFilesDir, MARKER).path)
    val keep =
        SavedKeep(
            androidSavedKeepStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            wipePending = marker::exists,
        )
    val audio = AudioSwitch()
    val files = FileSwitch(AndroidFileDisk(context))

    /** Only for a damaged database. A wipe needs it not: the mesh ends with the process. */
    val mesh = MeshSwitch(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    val service =
        DefaultWipeService(
            marker = marker,
            steps =
                AppWipeSteps(
                    secrets,
                    databaseKeys,
                    keyCalls,
                    radio,
                    database,
                    keep,
                    marker,
                    AndroidPlatformWipe(context, stopMeshService),
                    audio,
                    files,
                ),
            scope = MainScope(),
            clock = SystemClocks.monotonic,
            afterWipe = restart,
        )

    private companion object {
        const val MARKER = "wipe.marker"
    }
}
