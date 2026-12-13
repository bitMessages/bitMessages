// Voice notes on one phone (package C): the platform recorder, player and joiner, the draft files and the
// microphone permission. MediaRecorder / MediaPlayer on Android, AVAudioRecorder / AVAudioPlayer on iOS; no codec of
// our own. Sending is M7 (ADR-017 keeps the mic disabled until after the beta).
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
        }
    }
}
