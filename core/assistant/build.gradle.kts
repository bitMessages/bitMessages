// The assistant (ADR-050): the built-in model of the phone behind one engine interface, and AssistantRepository over
// it and the assistant table. Android: Gemini Nano through the ML Kit Prompt API (AICore); Apple: Foundation Models
// through a Swift bridge the app passes in (AssistantBridge in :sharedUI). Nothing here downloads a model.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.database)
            implementation(projects.core.common)
        }
        androidMain.dependencies {
            implementation(libs.mlkit.genai.prompt)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
        }
    }
}
