// Test doubles shared by commonTest source sets (architecture §10): the fake radio and its air, an
// in-memory database, an in-memory secret store. Consumed only from tests.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.transport)
            api(projects.core.database)
            api(projects.core.vault)
            implementation(projects.core.common)
            implementation(libs.sqldelight.async.extensions)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.driver)
        }
        nativeMain.dependencies {
            implementation(libs.sqldelight.native)
        }
    }
}
