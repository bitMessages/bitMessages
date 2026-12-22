// Voice notes on one phone (package C): the platform implementations of the audio interfaces in core:domain
// (domain/audio, ADR-040) and their bindings. MediaRecorder / MediaPlayer on Android, AVAudioRecorder / AVAudioPlayer
// on iOS; no codec of our own. Sending is M7 (ADR-017 keeps the mic disabled until after the beta).
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.common)
            // The microphone permission from common code (ADR-056); grant-camera holds Grant's iOS microphone handler.
            implementation(libs.grant.core)
            implementation(libs.grant.camera)
        }
        commonTest.dependencies {
            implementation(libs.grant.testing)
        }
    }
}
