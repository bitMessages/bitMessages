package com.yet1other.bit.permissions

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnResume
import com.yet1other.bit.domain.device.BluetoothAccess
import dev.brewkits.grant.GrantFactory
import dev.brewkits.grant.ServiceFactory
import dev.brewkits.grant.bluetooth.GrantBluetooth
import dev.brewkits.grant.utils.SimulatorDetector
import kotlinx.coroutines.MainScope
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways

/** Reads the answer without asking the question. For the launch, before there is a graph with a [BluetoothAccess]. */
fun nativeBluetoothAllowed(): Boolean = CBManager.authorization == CBManagerAuthorizationAllowedAlways

/**
 * Bluetooth access on iOS, through Grant (ADR-056): the one `CBManager` authorization, asked for by making a central
 * manager. Re-read each time the app becomes active ([lifecycle] resumes), back from Settings or from the system
 * prompt. Main thread.
 *
 * Grant reports Bluetooth as granted on the simulator by default; that is turned off so the simulator asks and answers
 * as it did before Grant.
 */
fun nativeBluetoothAccess(lifecycle: Lifecycle): BluetoothAccess {
    GrantBluetooth.initialize()
    SimulatorDetector.mockSimulatorGranted = false
    val access =
        GrantBluetoothAccess(
            grants = GrantFactory.create(null),
            services = ServiceFactory.createServiceManager(),
            needsLocationServices = false,
            scope = MainScope(),
        )
    lifecycle.doOnResume(block = access::refresh)
    return access
}
