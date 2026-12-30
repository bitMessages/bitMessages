package com.yet1other.bit.permissions

import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantManager
import dev.brewkits.grant.GrantStatus
import dev.brewkits.grant.ServiceManager
import dev.brewkits.grant.ServiceStatus
import dev.brewkits.grant.ServiceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The Bluetooth permissions of architecture §7.3 through Grant (ADR-056), the same code on Android and iOS.
 *
 * What is asked for: [AppGrant.BLUETOOTH] (Android 12+: scan and connect, "Nearby devices"; Android 10 and 11: fine
 * location; iOS: the one Bluetooth authorization) and [AppGrant.BLUETOOTH_ADVERTISE] (Android 12+ only; granted with
 * nothing to ask elsewhere), in one system dialog. Background location for M8 is not asked for yet.
 *
 * [needsLocationServices] is true on Android 10 and 11, where scanning finds nothing while location services are off:
 * all granted then reads as [BluetoothPermission.LocationOff] until they are on.
 *
 * [refresh] re-reads the state; the platform factories call it when the app comes back to the foreground (from the
 * system settings, for one). The first read starts undispatched in the constructor: Grant answers without suspending on
 * both platforms when called on the main thread, so [permission] holds the real state as soon as this object exists, as
 * the screens and the mesh service expect when they read its value once.
 */
internal class GrantBluetoothAccess(
    private val grants: GrantManager,
    private val services: ServiceManager,
    private val needsLocationServices: Boolean,
    private val scope: CoroutineScope,
) : BluetoothAccess {
    private val state = MutableStateFlow(BluetoothPermission.NotAsked)

    override val permission: StateFlow<BluetoothPermission> = state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.value = read() }
    }

    override suspend fun request(): BluetoothPermission {
        val missing = GRANTS.filter { grants.checkStatus(it) != GrantStatus.GRANTED }
        if (missing.isNotEmpty()) grants.request(missing)
        return read().also { state.value = it }
    }

    override fun openSettings() = grants.openSettings()

    override fun openLocationSettings() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { services.openServiceSettings(ServiceType.LOCATION_GPS) }
    }

    private suspend fun read(): BluetoothPermission {
        val statuses = GRANTS.map { grants.checkStatus(it) }
        return when {
            statuses.all { it == GrantStatus.GRANTED } ->
                if (needsLocationServices && locationOff()) BluetoothPermission.LocationOff
                else BluetoothPermission.Granted
            // Asked and refused, now or for good (also a "Nearby devices" half granted): the screens offer the
            // settings.
            statuses.any { it in REFUSED } -> BluetoothPermission.Denied
            // Never asked, or a request still open (BUSY): the screens offer the system dialog.
            else -> BluetoothPermission.NotAsked
        }
    }

    private suspend fun locationOff(): Boolean =
        services.checkServiceStatus(ServiceType.LOCATION_GPS) == ServiceStatus.DISABLED

    private companion object {
        val GRANTS = listOf(AppGrant.BLUETOOTH, AppGrant.BLUETOOTH_ADVERTISE)
        val REFUSED = setOf(GrantStatus.DENIED, GrantStatus.DENIED_ALWAYS, GrantStatus.PARTIAL_GRANTED)
    }
}
