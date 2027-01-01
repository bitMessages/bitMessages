package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission

internal class FakeMicrophone : MicrophoneAccess {
    var permission = MicrophonePermission.Granted

    /** What the user answers to the system. */
    var answer = MicrophonePermission.Granted
    var settingsOpened = 0

    override suspend fun current(): MicrophonePermission = permission

    override suspend fun request(): MicrophonePermission {
        if (permission == MicrophonePermission.NotAsked) permission = answer
        return permission
    }

    override fun openSettings() {
        settingsOpened++
    }
}
