plugins {
    alias(libs.plugins.local.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // The steps of the New message sheet (ADR-061).
            api(projects.feature.avatar)
            api(projects.feature.groups)
            api(projects.feature.verify)
        }
    }
}
