plugins {
    alias(libs.plugins.local.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.feature.tab.chats)
            api(projects.feature.tab.people)
            api(projects.feature.tab.outbox)
            api(projects.feature.tab.settings)
            api(projects.feature.chat)
            api(projects.feature.profile)
            api(projects.feature.live)
            api(projects.feature.assistant)
        }
    }
}
