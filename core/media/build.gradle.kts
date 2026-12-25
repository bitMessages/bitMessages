// Photos (ADR-049 §2): a picked picture becomes a small JPEG without metadata, checked by our own list of allowed segments.
plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.metro)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.common)
        }
    }
}
