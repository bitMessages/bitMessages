package com.yet1other.bit.permissions

import com.yet1other.bit.domain.device.BluetoothPermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantStatus
import dev.brewkits.grant.ServiceStatus
import dev.brewkits.grant.testing.FakeServiceManager
import dev.brewkits.grant.testing.MultiGrantFakeManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class GrantBluetoothAccessTest {
    private val grants = MultiGrantFakeManager()
    private val services = FakeServiceManager()

    private fun TestScope.access(needsLocationServices: Boolean = false) =
        GrantBluetoothAccess(
            grants = grants,
            services = services,
            needsLocationServices = needsLocationServices,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

    private fun set(bluetooth: GrantStatus, advertise: GrantStatus = bluetooth) {
        grants.setStatus(AppGrant.BLUETOOTH, bluetooth)
        grants.setStatus(AppGrant.BLUETOOTH_ADVERTISE, advertise)
    }

    @Test
    fun theStateIsReadWhenTheAccessIsMade() = runTest {
        set(GrantStatus.GRANTED)

        assertEquals(BluetoothPermission.Granted, access().permission.value)
    }

    @Test
    fun neverAskedReadsAsNotAsked() = runTest {
        assertEquals(BluetoothPermission.NotAsked, access().permission.value)
    }

    @Test
    fun aRefusalNowOrForGoodReadsAsDenied() = runTest {
        set(GrantStatus.DENIED)
        assertEquals(BluetoothPermission.Denied, access().permission.value)

        set(GrantStatus.DENIED_ALWAYS)
        assertEquals(BluetoothPermission.Denied, access().permission.value)
    }

    @Test
    fun oneRefusedHalfIsDenied() = runTest {
        set(bluetooth = GrantStatus.GRANTED, advertise = GrantStatus.DENIED_ALWAYS)

        assertEquals(BluetoothPermission.Denied, access().permission.value)
    }

    @Test
    fun grantedWithLocationServicesOffReadsAsLocationOffWhereScanningNeedsThem() = runTest {
        set(GrantStatus.GRANTED)
        services.mockStatus = ServiceStatus.DISABLED

        assertEquals(BluetoothPermission.LocationOff, access(needsLocationServices = true).permission.value)
        assertEquals(BluetoothPermission.Granted, access(needsLocationServices = false).permission.value)
    }

    @Test
    fun locationServicesAreNotReadUntilBothPermissionsAreGranted() = runTest {
        services.mockStatus = ServiceStatus.DISABLED

        assertEquals(BluetoothPermission.NotAsked, access(needsLocationServices = true).permission.value)
        assertTrue(services.serviceCheckCalls.isEmpty())
    }

    @Test
    fun requestAsksForWhatIsMissingAndPublishesTheAnswer() = runTest {
        set(bluetooth = GrantStatus.GRANTED, advertise = GrantStatus.NOT_DETERMINED)
        val access = access()

        assertEquals(BluetoothPermission.Granted, access.request())
        assertEquals(BluetoothPermission.Granted, access.permission.value)
        assertFalse(grants.isRequestCalled(AppGrant.BLUETOOTH))
        assertTrue(grants.isRequestCalled(AppGrant.BLUETOOTH_ADVERTISE))
    }

    @Test
    fun aRefusedRequestReadsAsDenied() = runTest {
        grants.setRequestResult(AppGrant.BLUETOOTH, GrantStatus.DENIED)
        grants.setRequestResult(AppGrant.BLUETOOTH_ADVERTISE, GrantStatus.DENIED)
        val access = access()

        assertEquals(BluetoothPermission.Denied, access.request())
        assertEquals(BluetoothPermission.Denied, access.permission.value)
    }

    @Test
    fun requestDoesNotAskAgainWhenEverythingIsGranted() = runTest {
        set(GrantStatus.GRANTED)

        assertEquals(BluetoothPermission.Granted, access().request())
        assertEquals(0, grants.requestCount)
    }

    @Test
    fun refreshPicksUpAChangeMadeInTheSystemSettings() = runTest {
        set(GrantStatus.DENIED_ALWAYS)
        val access = access()

        set(GrantStatus.GRANTED)
        access.refresh()

        assertEquals(BluetoothPermission.Granted, access.permission.value)
    }

    @Test
    fun theSettingsLinksOpenTheAppSettingsAndTheLocationSettings() = runTest {
        val access = access(needsLocationServices = true)

        access.openSettings()
        access.openLocationSettings()

        assertTrue(grants.openSettingsCalled)
        assertTrue(services.openServiceSettingsCalled)
    }
}
