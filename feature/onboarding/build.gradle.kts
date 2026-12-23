plugins {
    alias(libs.plugins.local.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // The avatar picker over the identity step.
            api(projects.feature.avatar)
        }
    }
}
