// Emergency wipe (M9, architecture §2.7, §3.7, §6.6): the hold, the wipe marker and the order of the erase steps.
// What each step erases is the app's (shared/logic): this module knows no database, vault or radio.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.domain)
            implementation(projects.core.common)
        }
    }
}
