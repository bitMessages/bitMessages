// Delivery (architecture §2.5): the Outbox over the database, the delivery state machine, the receiver with
// its acks, and the runtime that builds the stack per run. Persistence of delivery state lives here (ADR-001).
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    // The simulated-mesh tests open real SQLite databases (system SQLite on iOS, as in :core:database).
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        binaries.configureEach { linkerOpts("-lsqlite3") }
    }
    sourceSets {
        commonMain.dependencies {
            api(projects.core.protocol)
            // The check of a received photo and the free space for it (ADR-049). api: the app graph finds its bindings through this.
            api(projects.core.media)
            implementation(projects.core.domain)
            implementation(projects.core.common)
            implementation(projects.core.database)
            implementation(projects.core.vault)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
