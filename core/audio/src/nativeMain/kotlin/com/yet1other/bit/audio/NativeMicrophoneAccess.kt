package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.MicrophoneAccess
import dev.brewkits.grant.GrantFactory
import dev.brewkits.grant.camera.GrantCamera
import platform.Foundation.NSBundle

/**
 * The audio session's record permission through Grant. Asking without NSMicrophoneUsageDescription in Info.plist
 * ends the app, and the app has none while the mic is disabled (ADR-017): then the answer is denied and Grant is not
 * called. The PR of package C has the Info.plist text for M7.
 */
internal fun nativeMicrophoneAccess(): MicrophoneAccess {
    GrantCamera.initialize()
    return GrantMicrophoneAccess(GrantFactory.create(null)) {
        NSBundle.mainBundle.objectForInfoDictionaryKey(USAGE_KEY) != null
    }
}

private const val USAGE_KEY = "NSMicrophoneUsageDescription"
