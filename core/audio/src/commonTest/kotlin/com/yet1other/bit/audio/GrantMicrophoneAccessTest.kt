package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.MicrophonePermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantStatus
import dev.brewkits.grant.testing.MultiGrantFakeManager
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrantMicrophoneAccessTest {
    private val grants = MultiGrantFakeManager()

    @Test
    fun undeclaredIsDeniedAndNeverAsked() = runTest {
        val access = GrantMicrophoneAccess(grants, declared = { false })

        assertEquals(MicrophonePermission.Denied, access.current())
        assertEquals(MicrophonePermission.Denied, access.request())
        assertFalse(grants.isRequestCalled(AppGrant.MICROPHONE))
    }

    @Test
    fun statusesMapToTheThreeAnswers() = runTest {
        val access = GrantMicrophoneAccess(grants, declared = { true })

        assertEquals(MicrophonePermission.NotAsked, access.current())
        grants.setStatus(AppGrant.MICROPHONE, GrantStatus.GRANTED)
        assertEquals(MicrophonePermission.Granted, access.current())
        grants.setStatus(AppGrant.MICROPHONE, GrantStatus.DENIED_ALWAYS)
        assertEquals(MicrophonePermission.Denied, access.current())
    }

    @Test
    fun requestAsksOnlyWhenNotAskedYet() = runTest {
        val access = GrantMicrophoneAccess(grants, declared = { true })
        grants.setRequestResult(AppGrant.MICROPHONE, GrantStatus.GRANTED)

        assertEquals(MicrophonePermission.Granted, access.request())
        assertTrue(grants.isRequestCalled(AppGrant.MICROPHONE))

        assertEquals(MicrophonePermission.Granted, access.request())
        assertEquals(1, grants.requestCount)
    }

    @Test
    fun aRefusedRequestIsDenied() = runTest {
        val access = GrantMicrophoneAccess(grants, declared = { true })
        grants.setRequestResult(AppGrant.MICROPHONE, GrantStatus.DENIED)

        assertEquals(MicrophonePermission.Denied, access.request())
    }
}
