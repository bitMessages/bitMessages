package com.yet1other.bit.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission

/**
 * RECORD_AUDIO. While the app does not declare it (ADR-017), the answer is always [MicrophonePermission.Denied] and
 * nothing is asked. Asking needs an Activity, as Bluetooth does: when M7 adds the permission, the app's permission
 * controller takes over [request] (the PR of package C has the manifest line).
 */
internal class AndroidMicrophoneAccess(private val context: Context) : MicrophoneAccess {

    override suspend fun current(): MicrophonePermission = when {
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
            MicrophonePermission.Granted
        !declared() -> MicrophonePermission.Denied
        else -> MicrophonePermission.NotAsked
    }

    override suspend fun request(): MicrophonePermission = current()

    private fun declared(): Boolean {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions.orEmpty().contains(Manifest.permission.RECORD_AUDIO)
    }
}
