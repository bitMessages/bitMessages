// The Compose UI for Android and iOS. iOS links it as the static `SharedUI` framework
// (app/iosApp runs :sharedUI:embedAndSignAppleFrameworkForXcode).
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.local.compose.multiplatform)
}

kotlin {
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "SharedUI"
            isStatic = true
            binaryOption("bundleId", "${providers.gradleProperty("app.basePackage").get()}.sharedui")
        }
    }

    android {
        androidResources {
            enable = true
        }
    }

    compilerOptions {
        optIn.add("com.arkivanov.decompose.ExperimentalDecomposeApi")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }

    sourceSets {
        androidMain.dependencies {
            // navigationevent 1.2.0 ignores back events sent to a removed input. 1.1.1 (from Compose 1.13.0) throws,
            // which crashed the app on an edge swipe that dismissed a DropdownMenu (V1B6/crash-a, b/515890298).
            // Drop this line when Compose brings 1.2.0 or later itself.
            implementation(libs.androidx.navigationevent)
        }
        iosMain.dependencies {
            // IosApp creates the platform radio (Blue Falcon) and hands it to AppRoot.
            implementation(projects.core.transport)
        }
        commonMain.dependencies {
            api(projects.sharedLogic)
            implementation(projects.core.resources)
            implementation(libs.decompose.compose)
            implementation(libs.decompose.compose.experimental)
            implementation(libs.compose.material3.adaptive.navigationSuite)
            implementation(libs.qrose)
            implementation(libs.haze)
            implementation(libs.haze.blur)
            // Plays the Noto animated emoji in emoji-only messages.
            implementation(libs.compottie)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
    }
}

composeCompiler {
    // Domain and component models are immutable data classes: compare them by equality (see the file).
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

// The iOS release framework never contains the debug tools (raw mode before M2, ADR-027) nor the voice-note recorder
// and microphone request, which App Store review refuses without microphone text in Info.plist (ADR-017, ADR-040).
// Links the release framework without the debug-tools property (as Xcode Release does) and scans the binary.
abstract class VerifyFrameworkHasNoDebugTools : DefaultTask() {
    @get:InputDirectory abstract val frameworkDir: DirectoryProperty
    @get:Input abstract val forbidden: ListProperty<String>

    @TaskAction
    fun verify() {
        val binary = frameworkDir.get().asFile.resolve("SharedUI")
        if (!binary.exists()) throw GradleException("no framework binary at $binary")
        val text = String(binary.readBytes(), Charsets.ISO_8859_1)
        val found = forbidden.get().filter { it in text }
        if (found.isNotEmpty()) throw GradleException("${binary.name} contains ${found.joinToString()}")
        logger.lifecycle("None of ${forbidden.get().joinToString()} in ${binary.path}")
    }
}

tasks.register<VerifyFrameworkHasNoDebugTools>("verifyReleaseFrameworkHasNoDebugTools") {
    group = "verification"
    description = "Links the iosArm64 release framework and fails if it contains the debug tools or the recorder."
    dependsOn("linkReleaseFrameworkIosArm64")
    frameworkDir.set(layout.buildDirectory.dir("bin/iosArm64/releaseFramework/SharedUI.framework"))
    forbidden.set(
        listOf(
            providers.gradleProperty("app.basePackage").get() + ".debugtools",
            "AVAudioRecorder",
            "requestRecordPermission",
        ),
    )
}
