plugins {
    alias(libs.plugins.local.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // The voice recorder (package C): the platform recorder, player and draft files.
            implementation(projects.core.audio)
        }
    }
}
