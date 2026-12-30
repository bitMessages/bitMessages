plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
            implementation(libs.kotlinx.io.core)
        }
        // Tests read the debug log lines that device-run scripts match (Kermit's writers).
        commonTest.dependencies { implementation(libs.kermit) }
        val bleMain =
            create("bleMain") {
                dependsOn(commonMain.get())
                dependencies {
                    implementation(libs.blueFalcon.core)
                    implementation(libs.blueFalcon.peripheral)
                }
            }
        androidMain {
            dependsOn(bleMain)
            dependencies { implementation(libs.blueFalcon.engine.android) }
        }
        iosMain {
            dependsOn(bleMain)
            dependencies { implementation(libs.blueFalcon.engine.ios) }
        }
    }
}
