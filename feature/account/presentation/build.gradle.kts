plugins {
    alias(libs.plugins.sunup.kmp.compose)
}

// The optional Sunup account: sign in with an email code, the profile, "You", privacy,
// sign out, delete account. Talks to AccountRepository (:core:domain) only.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.designSystem)

            // The system Back inside sign-in (code -> email).
            implementation(libs.compose.ui.backhandler)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
        }
    }
}
