import java.util.Properties

plugins {
    alias(libs.plugins.sunup.kmp.library)
    alias(libs.plugins.kotlinSerialization)
}

// Sunup's online side (accounts, later backup and friends): the only module that knows
// Supabase. Features see it through the repository interfaces in :core:domain.
// Nothing here may sit on the path from "alarm scheduled" to "alarm rings" (Rule #1).

// The project's URL and publishable key come from local.properties (see docs/SUPABASE.md),
// so they stay out of Git. Without them the generated values are empty and the app simply
// has no account features.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val supabaseUrl: String = localProperties.getProperty("supabase.url").orEmpty().trim()
val supabasePublishableKey: String = localProperties.getProperty("supabase.publishableKey").orEmpty().trim()

val generateSupabaseConfig by tasks.registering {
    val url = supabaseUrl
    val key = supabasePublishableKey
    val outputDir = layout.buildDirectory.dir("generated/supabaseConfig/commonMain/kotlin")
    inputs.property("supabaseUrl", url)
    inputs.property("supabasePublishableKey", key)
    outputs.dir(outputDir)
    doLast {
        fun String.asKotlinLiteral() = replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
        val folder = outputDir.get().asFile.resolve("dev/victorc/sunup/core/sync")
        folder.mkdirs()
        folder.resolve("GeneratedSupabaseConfig.kt").writeText(
            """
            |package dev.victorc.sunup.core.sync
            |
            |/** Written by :core:sync's build from local.properties. Empty when not set. */
            |internal object GeneratedSupabaseConfig {
            |    const val URL: String = "${url.asKotlinLiteral()}"
            |    const val PUBLISHABLE_KEY: String = "${key.asKotlinLiteral()}"
            |}
            |
            """.trimMargin(),
        )
    }
}

kotlin {
    sourceSets {
        commonMain {
            // The task's output folder is a source folder, so compiling runs the task first.
            kotlin.srcDir(generateSupabaseConfig)
            dependencies {
                api(projects.core.domain)

                // The backup reads the phone's tables (rows changed since the last backup).
                implementation(projects.core.database)

                implementation(project.dependencies.platform(libs.supabase.bom))
                implementation(libs.supabase.auth)
                implementation(libs.supabase.postgrest)
                implementation(libs.supabase.functions)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.core)
            }
        }
        // supabase-kt talks through Ktor; each platform brings its own engine.
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}
