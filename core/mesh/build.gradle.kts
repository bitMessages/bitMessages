plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    // :core:testing (the fake radio) brings SQLite with it.
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach { linkerOpts("-lsqlite3") }
    }
    sourceSets {
        commonMain.dependencies {
            api(projects.core.transport)
            implementation(projects.core.common)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            // The whole stack over the mesh (FullStackRelaySimTest). Tests only: production code points the other way.
            implementation(projects.core.messaging)
        }
    }
}
