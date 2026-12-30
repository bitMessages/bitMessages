// Shared strings, images and the app theme (Compose Multiplatform resources): one source for Android and iOS.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.local.compose.multiplatform)
}

kotlin {
    android {
        androidResources {
            enable = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            // Reads files/aboutlibraries.json, the open-source licenses (see shared/ui/build.gradle.kts).
            api(libs.aboutlibraries.core)
        }
        getByName("androidHostTest").dependencies {
            // The Android stub of org.json does nothing; aboutlibraries-core parses with it on Android.
            implementation(libs.orgJson)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "${providers.gradleProperty("app.basePackage").get()}.resources"
    generateResClass = always
}

// LibrariesTest and DrawableXmlTest read these files straight from the source tree, so declare them, or Gradle takes
// the tests as up to date (or from the cache) after a catalog, library list or icon change.
tasks.withType<Test>().configureEach {
    // aboutlibraries-core is Java 21 bytecode, so these host tests run on a 21 JVM (the app's toolchain is 17;
    // on Android, D8 turns the classes into dex as usual).
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    inputs
        .file(layout.settingsDirectory.file("gradle/libs.versions.toml"))
        .withPropertyName("versionCatalog")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .file(layout.projectDirectory.file("src/commonMain/composeResources/files/aboutlibraries.json"))
        .withPropertyName("libraries")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .files(
            fileTree(layout.projectDirectory.dir("src/commonMain/composeResources")) {
                include("drawable/**/*.xml", "drawable-*/**/*.xml")
            },
        )
        .withPropertyName("xmlDrawables")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
