// The application graph (Metro): every module's bindings meet here, with the platform parts
// (Android Context, database drivers, the BLE radio, the secret store) provided by AndroidAppGraph / NativeAppGraph.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

// Debug tools (the device-test deep links) on Apple targets: one Gradle run builds one Xcode configuration, so
// they are chosen here. The Xcode build phase passes -Pbitmessage.debugTools=true for Debug only; a Release build
// with it is refused. Android chooses per build type in :androidApp (debugImplementation).
val debugTools = providers.gradleProperty("bitmessage.debugTools").map(String::toBoolean).getOrElse(false)
val xcodeConfiguration = providers.environmentVariable("CONFIGURATION").orNull
if (debugTools && xcodeConfiguration?.startsWith("Release") == true) {
    throw GradleException("Debug tools must not be built into a Release configuration.")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // What the UI renders and the apps start.
            api(projects.core.domain)
            api(projects.core.messaging)
            api(projects.feature.root)
            api(projects.feature.tab.main)
            api(projects.feature.tab.chats)
            api(projects.feature.tab.people)
            api(projects.feature.tab.outbox)
            api(projects.feature.tab.settings)
            api(projects.feature.profile)
            api(projects.feature.groupchat)
            api(projects.feature.live)
            api(projects.feature.assistant)
            api(projects.feature.media)
            api(projects.feature.wipe)
            api(projects.feature.pairing)
            api(libs.bundles.decompose)
            // Not exposed: they contribute bindings to the graph, which provides their platform parts.
            implementation(projects.core.common)
            implementation(projects.core.data)
            implementation(projects.core.database)
            implementation(projects.core.transport)
            implementation(projects.core.mesh)
            implementation(projects.core.vault)
            implementation(projects.core.wipe)
            // The assistant on the built-in model (ADR-050); its engine is a platform part.
            implementation(projects.core.assistant)
        }
        // The voice-note recorder and player (core:audio). Android release builds keep them: the graph is built once
        // for both build types, and the release manifest has no RECORD_AUDIO, so the microphone reads as denied.
        androidMain.dependencies {
            implementation(projects.core.audio)
        }
        nativeMain {
            // AppRoot takes the app's Swift bridge to Apple Foundation Models (AppleModelBridge).
            dependencies { api(projects.core.assistant) }
            kotlin.srcDir(if (debugTools) "src/nativeDebugTools/kotlin" else "src/nativeRelease/kotlin")
            // Apple builds without the debug tools link no recorder (nativeRelease binds do-nothing parts) until
            // the microphone is turned on with its Info.plist text (ADR-017, ADR-040).
            if (debugTools) dependencies {
                implementation(projects.core.debugtools)
                implementation(projects.core.audio)
            }
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.sqldelight.driver)
            implementation(libs.mvikotlin)
        }
    }
}
