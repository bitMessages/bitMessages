package com.yet1other.bit.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.yet1other.bit.domain.audio.MicrophoneAccess
import dev.brewkits.grant.GrantFactory

/**
 * RECORD_AUDIO through Grant, which asks from its own activity. While the app does not declare it (ADR-017), the
 * answer is always denied and nothing is asked; M7 adds the manifest line (the PR of package C has it).
 */
internal fun androidMicrophoneAccess(context: Context): MicrophoneAccess =
    GrantMicrophoneAccess(GrantFactory.create(context.applicationContext)) { context.declaresRecordAudio() }

private fun Context.declaresRecordAudio(): Boolean {
    val info = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
    return info.requestedPermissions.orEmpty().contains(Manifest.permission.RECORD_AUDIO)
}
