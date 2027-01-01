package com.yet1other.bit

import android.content.Context
import com.yet1other.bit.background.ScreenPresence
import com.yet1other.bit.common.di.CommonBindings
import com.yet1other.bit.data.storage.openDatabase
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.androidDatabaseCheck
import com.yet1other.bit.database.driver.androidDatabaseDriverFactory
import com.yet1other.bit.database.driver.androidDatabaseExists
import com.yet1other.bit.database.driver.androidDatabaseFile
import com.yet1other.bit.di.createAndroidAppGraph
import com.yet1other.bit.domain.call.CallsSwitch
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.service.RadioStateReporter
import com.yet1other.bit.wipe.AndroidWipe
import kotlinx.coroutines.MainScope

/**
 * The Android launch: an unfinished emergency wipe is finished first (architecture §7.5), then the database check, then
 * the graph if the file can be opened, now or at a later try. [bluetooth] and [notifications] are asked for only then,
 * so none of the screens without an app creates them. Main thread, once per process.
 *
 * After a wipe [restartApp] starts the process again on C1; it also starts the app anew over a database that was found
 * damaged and is whole at the next try. [stopMeshService] stops the foreground service at the start of a wipe, and when
 * the database is found damaged.
 *
 * [radioState] reaches the radio only when there is a graph, and before it is built: the graph starts the mesh. It also
 * tells the graph whether the app is on screen.
 */
fun startAndroidApp(
    context: Context,
    bluetooth: () -> BluetoothAccess,
    notifications: () -> NotificationAccess,
    radioState: RadioStateReporter,
    stopMeshService: () -> Unit,
    restartApp: () -> Unit,
    calls: CallsSwitch,
): AppLauncher {
    val wipe = AndroidWipe(context.applicationContext, stopMeshService, restartApp)
    val check = { key: DatabaseKey -> androidDatabaseCheck(context, key, CommonBindings.provideAppDispatchers()) }
    return AppLauncher(
        wipe = wipe.service,
        radios = wipe.radio,
        databases = wipe.database,
        keyCalls = wipe.keyCalls,
        open = { openDatabase(androidDatabaseFile(context), wipe.databaseKeys) },
        scope = MainScope(),
        databaseExists = { androidDatabaseExists(context) },
        check = check,
        stopApp = {
            wipe.mesh.end()
            wipe.audio.stop()
            stopMeshService()
        },
        restart = restartApp,
    ) { key ->
        radioState.attach(wipe.powerProfiles)
        createAndroidAppGraph(
                context = context,
                bluetooth = bluetooth(),
                notifications = notifications(),
                presence = ScreenPresence(radioState.inFront),
                radio = wipe.radio.current(),
                database = wipe.database.current(androidDatabaseDriverFactory(context, key), check(key)),
                secrets = wipe.secrets,
                wipe = wipe.service,
                calls = calls,
            )
            .also {
                wipe.keep.attach(it.savedRestore)
                wipe.audio.attach(it.audioShutdown)
                wipe.files.attach(it.fileStore)
                wipe.mesh.attach(it.meshRuntime)
            }
    }
}
