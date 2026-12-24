package com.yet1other.bit.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.yet1other.bit.domain.audio.MicrophoneAccess
import dev.brewkits.grant.GrantFactory

/**
 * RECORD_AUDIO through Grant, which asks from its own activity. The app's manifest declares it; a build without the
 * line reads as denied and asks nothing.
 */
internal fun androidMicrophoneAccess(context: Context): MicrophoneAccess =
    GrantMicrophoneAccess(GrantFactory.create(context.applicationContext)) { context.declaresRecordAudio() }

private fun Context.declaresRecordAudio(): Boolean {
    val info = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
    return info.requestedPermissions.orEmpty().contains(Manifest.permission.RECORD_AUDIO)
}
