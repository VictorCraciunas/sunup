plugins {
    alias(libs.plugins.sunup.kmp.compose)
}

// The Friends tab: friends and when they woke up, requests, adding a friend (username, invite
// code, invite link), remove and block. Talks to FriendsRepository (:core:domain) only.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.designSystem)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
        }
    }
}
