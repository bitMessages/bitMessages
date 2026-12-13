package com.yet1other.bit

import android.content.Context
import com.yet1other.bit.database.driver.androidDatabaseVersionCheck
import com.yet1other.bit.di.createAndroidAppGraph
import com.yet1other.bit.domain.device.BluetoothAccess

/**
 * The Android launch: the database check, then the graph if the file can be opened. [bluetooth] is asked for only
 * then, so the newer-database screen creates no Bluetooth access either. Main thread, once per process.
 */
fun startAndroidApp(context: Context, bluetooth: () -> BluetoothAccess): AppStart =
    startApp(androidDatabaseVersionCheck(context)) { createAndroidAppGraph(context, bluetooth()) }
