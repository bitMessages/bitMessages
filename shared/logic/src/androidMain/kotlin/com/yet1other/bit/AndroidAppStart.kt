package com.yet1other.bit

import android.content.Context
import com.yet1other.bit.database.driver.androidDatabaseDriverFactory
import com.yet1other.bit.database.driver.androidDatabaseVersionCheck
import com.yet1other.bit.di.createAndroidAppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.wipe.AndroidWipe

/**
 * The Android launch: an unfinished emergency wipe is finished first (architecture §7.5), then the database check,
 * then the graph if the file can be opened. [bluetooth] is asked for only then, so the newer-database screen creates
 * no Bluetooth access either. Main thread, once per process.
 *
 * After a wipe [restartApp] starts the process again on C1; [stopMeshService] stops the foreground service at the
 * start of a wipe.
 */
fun startAndroidApp(
    context: Context,
    bluetooth: () -> BluetoothAccess,
    stopMeshService: () -> Unit,
    restartApp: () -> Unit,
): AppStart {
    val wipe = AndroidWipe(context.applicationContext, stopMeshService, restartApp)
    wipe.resumeIfMarked()
    return startApp(androidDatabaseVersionCheck(context)) {
        createAndroidAppGraph(
            context = context,
            bluetooth = bluetooth(),
            radio = wipe.radio.current(),
            database = wipe.database.current(androidDatabaseDriverFactory(context)),
            secrets = wipe.secrets,
            wipe = wipe.service,
        ).also { wipe.keep.attach(it.savedMessages, it.chatRepository) }
    }
}
