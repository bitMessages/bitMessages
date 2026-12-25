// Repository implementations: domain interfaces over the database and :core:messaging (ADR-001).
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    // LiveTwoPhonesTest opens real SQLite databases (system SQLite on iOS, as in :core:messaging).
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach { linkerOpts("-lsqlite3") }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.database)
            implementation(projects.core.messaging)
            implementation(projects.core.vault)
            implementation(projects.core.crypto)
            // The free space a photo waits for (ADR-049 §4).
            implementation(projects.core.media)
            implementation(projects.core.common)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
