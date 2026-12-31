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

// Older Android versions name two languages by codes that ISO 639 dropped: "iw" for Hebrew and "in" for Indonesian.
// Compose looks for a folder of exactly that name, so these two folders go in under both names.
val composeResourcesWithOldCodes by
    tasks.registering(Sync::class) {
        val source = layout.projectDirectory.dir("src/commonMain/composeResources")
        from(source)
        from(source.dir("values-he")) { into("values-iw") }
        from(source.dir("values-id")) { into("values-in") }
        into(layout.buildDirectory.dir("composeResourcesWithOldCodes"))
    }

compose.resources {
    customDirectory(
        sourceSetName = "commonMain",
        directoryProvider =
            composeResourcesWithOldCodes.map { layout.buildDirectory.dir("composeResourcesWithOldCodes").get() },
    )
    publicResClass = true
    packageOfResClass = "${providers.gradleProperty("app.basePackage").get()}.resources"
    generateResClass = always
}

// LibrariesTest, DrawableXmlTest and the tests of the strings read these files straight from the source tree, so
// declare
// them, or Gradle takes the tests as up to date (or from the cache) after a catalog, library list, icon or string
// change.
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
    inputs
        .files(
            fileTree(layout.projectDirectory.dir("src/commonMain/composeResources")) { include("values*/**/*.xml") },
            fileTree(layout.projectDirectory.dir("translated-english")),
            fileTree(layout.settingsDirectory.dir("app/androidApp/src/main/res")) {
                include("values*/strings.xml", "xml/locales_config.xml")
            },
            fileTree(layout.settingsDirectory.dir("app/iosApp")) {
                include("iosApp/*.lproj/InfoPlist.strings", "iosApp.xcodeproj/project.pbxproj")
            },
        )
        .withPropertyName("translations")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
