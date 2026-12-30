package com.yet1other.bit.permissions

import com.yet1other.bit.domain.device.NotificationPermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantStatus
import dev.brewkits.grant.testing.MultiGrantFakeManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class GrantNotificationAccessTest {
    private val grants = MultiGrantFakeManager()
    private var enabledInSystem = true
    private var settingsOpened = 0

    private fun TestScope.access() =
        GrantNotificationAccess(
            grants = grants,
            controlsLockScreenText = true,
            enabledInSystem = { enabledInSystem },
            openSystemSettings = { settingsOpened++ },
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

    @Test
    fun theStateIsReadWhenTheAccessIsMade() = runTest {
        assertEquals(NotificationPermission.NotAsked, access().permission.value)

        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.GRANTED)
        assertEquals(NotificationPermission.Granted, access().permission.value)

        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.DENIED_ALWAYS)
        assertEquals(NotificationPermission.Denied, access().permission.value)
    }

    @Test
    fun quietNotificationsAreAllowedNotifications() = runTest {
        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.PARTIAL_GRANTED)

        assertEquals(NotificationPermission.Granted, access().permission.value)
    }

    @Test
    fun turnedOffInTheSystemSettingsReadsAsDeniedWhereNoPermissionExists() = runTest {
        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.GRANTED)
        enabledInSystem = false

        assertEquals(NotificationPermission.Denied, access().permission.value)
    }

    @Test
    fun requestAsksOnceAndPublishesTheAnswer() = runTest {
        grants.setRequestResult(AppGrant.NOTIFICATION, GrantStatus.DENIED)
        val access = access()

        assertEquals(NotificationPermission.Denied, access.request())
        assertEquals(NotificationPermission.Denied, access.permission.value)
        assertTrue(grants.isRequestCalled(AppGrant.NOTIFICATION))
    }

    @Test
    fun requestDoesNotAskWhenGranted() = runTest {
        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.GRANTED)

        assertEquals(NotificationPermission.Granted, access().request())
        assertEquals(0, grants.requestCount)
    }

    @Test
    fun refreshPicksUpAChangeMadeInTheSystemSettings() = runTest {
        grants.setStatus(AppGrant.NOTIFICATION, GrantStatus.GRANTED)
        val access = access()

        enabledInSystem = false
        access.refresh()
        assertEquals(NotificationPermission.Denied, access.permission.value)
    }

    @Test
    fun openSettingsOpensTheSystemSettings() = runTest {
        access().openSettings()

        assertEquals(1, settingsOpened)
    }
}
