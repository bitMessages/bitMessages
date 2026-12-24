// Voice notes (ADR-040, draft amendment 1): the platform implementations of the audio interfaces in core:domain
// (domain/audio) and their bindings. Recording to a 16 kHz WAV draft with AudioRecord on Android and AVAudioRecorder
// on iOS; playing with MediaPlayer and AVAudioPlayer; Opus through the phones' own codecs (MediaCodec audio/opus,
// AVAudioConverter), so no codec of our own. VoiceNotes turns a draft into the frames sent inside the private chat
// and back. Notes are sent in ordered parts by core:messaging.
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

// The native tests run the phones' real codec and player on the simulator in CI; what they measured (frames,
// samples) goes to the CI log, since the reports are not otherwise read.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    testLogging { showStandardStreams = true }
}
