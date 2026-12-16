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
}

compose.resources {
    publicResClass = true
    packageOfResClass = "${providers.gradleProperty("app.basePackage").get()}.resources"
    generateResClass = always
}

// LicenseNoticesTest and NoticeBlocksTest read these files straight from the source tree, so declare them, or Gradle
// takes the tests as up to date (or from the cache) after a catalog or notices change.
tasks.withType<Test>().configureEach {
    inputs.file(layout.settingsDirectory.file("gradle/libs.versions.toml"))
        .withPropertyName("versionCatalog")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(layout.projectDirectory.file("src/commonMain/composeResources/files/licenses/notices.json"))
        .withPropertyName("licenseNotices")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
