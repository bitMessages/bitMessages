plugins {
    alias(libs.plugins.local.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.feature.onboarding)
            api(projects.feature.tab.main)
            api(projects.feature.wipe)
            api(projects.feature.call)
        }
    }
}
