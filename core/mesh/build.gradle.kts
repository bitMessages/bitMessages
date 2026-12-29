plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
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
