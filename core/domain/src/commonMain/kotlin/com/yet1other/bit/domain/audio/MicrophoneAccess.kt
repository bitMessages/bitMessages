package com.yet1other.bit.domain.audio

/**
 * The microphone permission, asked only on the first hold of the mic and on the first call. While the mic is disabled
 * (ADR-017) neither shipped app declares it (no RECORD_AUDIO, no NSMicrophoneUsageDescription), so both report
 * [MicrophonePermission.Denied] without asking the system: on iOS, asking without the usage text would end the app.
 */
interface MicrophoneAccess {
    /** Suspends because the system is asked through Grant (ADR-056); it answers at once on the main thread. */
    suspend fun current(): MicrophonePermission

    /** Asks the system when it has not been asked yet; otherwise returns [current]. */
    suspend fun request(): MicrophonePermission

    /** The settings of this app in the system: the only way back from [MicrophonePermission.Denied]. */
    fun openSettings()
}
