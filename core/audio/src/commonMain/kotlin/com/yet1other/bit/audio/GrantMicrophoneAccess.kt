package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantManager
import dev.brewkits.grant.GrantStatus

/**
 * The microphone permission through Grant (ADR-056), the same code on Android (RECORD_AUDIO) and iOS (the audio
 * session's record permission).
 *
 * Both apps declare it (RECORD_AUDIO in the manifest, NSMicrophoneUsageDescription in Info.plist). [declared] stays as
 * a guard: should a build lose the declaration, the answer is [MicrophonePermission.Denied] and Grant is not called at
 * all, since on iOS asking without the usage text would end the app.
 */
internal class GrantMicrophoneAccess(
    private val grants: GrantManager,
    private val declared: () -> Boolean,
) : MicrophoneAccess {

    override suspend fun current(): MicrophonePermission =
        if (declared()) grants.checkStatus(AppGrant.MICROPHONE).toPermission() else MicrophonePermission.Denied

    override suspend fun request(): MicrophonePermission {
        val now = current()
        if (now != MicrophonePermission.NotAsked) return now
        return grants.request(AppGrant.MICROPHONE).toPermission()
    }

    override fun openSettings() = grants.openSettings()

    private fun GrantStatus.toPermission(): MicrophonePermission =
        when (this) {
            GrantStatus.GRANTED -> MicrophonePermission.Granted
            GrantStatus.NOT_DETERMINED,
            GrantStatus.BUSY -> MicrophonePermission.NotAsked
            GrantStatus.DENIED,
            GrantStatus.DENIED_ALWAYS,
            GrantStatus.PARTIAL_GRANTED -> MicrophonePermission.Denied
        }
}
