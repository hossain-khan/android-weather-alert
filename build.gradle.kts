// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    // Applies the Android application plugin.
    // Project: https://developer.android.com/build
    alias(libs.plugins.android.application) apply false

    // Applies the Android library plugin.
    // Project: https://developer.android.com/build
    // https://developer.android.com/studio/projects/android-library
    alias(libs.plugins.android.library) apply false

    // Applies the Kotlin Android plugin.
    // Project: https://kotlinlang.org/docs/android-overview.html
    alias(libs.plugins.kotlin.android) apply false

    // Applies the Kotlin Compose plugin.
    // Project: https://developer.android.com/jetpack/compose
    alias(libs.plugins.kotlin.compose) apply false

    // Applies the Kotlin Parcelize plugin.
    // Project: https://developer.android.com/kotlin/parcelize
    alias(libs.plugins.kotlin.parcelize) apply false

    // Applies Kotlin serialization plugin.
    // Project: https://github.com/Kotlin/kotlinx.serialization
    alias(libs.plugins.kotlin.serialization) apply false

    // Applies the Kotlin KAPT (Kotlin Annotation Processing Tool) plugin.
    // Project: https://kotlinlang.org/docs/kapt.html
    alias(libs.plugins.kotlin.kapt) apply false

    // Applies the Kotlin Symbol Processing (KSP) plugin.
    // Project: https://github.com/google/ksp
    alias(libs.plugins.ksp) apply false

    // Room Gradle Plugin
    // https://developer.android.com/jetpack/androidx/releases/room#gradle-plugin
    alias(libs.plugins.androidx.room) apply false

    alias(libs.plugins.google.services) apply false

    // Firebase Crashlytics Gradle plugin
    // https://firebase.google.com/docs/crashlytics/get-started?platform=android#add-sdk
    alias(libs.plugins.firebase.crashlytics) apply false

    // Kover coverage for Kotlin projects
    // Project: https://github.com/Kotlin/kotlinx-kover
    alias(libs.plugins.kotlinx.kover)
}

// Kover configuration for multi-module coverage
// https://github.com/Kotlin/kotlinx-kover?tab=readme-ov-file#aggregating-reports-from-different-gradle-projects
kover {
    // Enable reports merging from all modules
    reports {
        filters {
            excludes {
                // Common exclusions for all modules
                androidGeneratedClasses()
                // Exclude generated code and UI boilerplate to focus coverage on business logic
                classes(
                    // Room Database & DAO generated implementations
                    "*_Impl*",
                    "*_Impl$*",
                    "*Dao_Impl*",
                    "*Database_Impl*",
                    // Metro / DI generated factories and binders
                    "*$$$*",
                    "*_Factory*",
                    "*Factory$*",
                    // Compose UI Composables, screens, themes, and views
                    "*.ui.theme.*",
                    "*ScreenKt*",
                    "*ViewKt*",
                    "*ContentKt*",
                    "*ComponentsKt*",
                    "*BottomSheetKt*",
                    "*PreviewKt*",
                    "*ComposableSingletons*",
                    // Compose-only screen file whose class name does not follow the *ScreenKt pattern
                    "*.ui.details.WeatherAlertDetailsKt*",
                    // Developer Portal: internal debug-only tooling, not shipped in production builds
                    "*.ui.devtools.*",
                    // Android UI entry points
                    "*Activity*",
                    "*Application*",
                )
                annotatedBy(
                    // Note: @Composable is deliberately NOT excluded - Circuit presenters
                    // implement present() as @Composable and that is where their logic lives.
                    "androidx.compose.ui.tooling.preview.Preview",
                    "*Parcelize",
                    "*Preview",
                    "javax.annotation.processing.Generated",
                )
            }
        }
        verify {
            rule {
                // Minimum line coverage for the aggregate report (same as app module)
                minBound(70)
            }
        }
    }
}

dependencies {
    // Add kover dependencies for all modules to aggregate coverage
    kover(project(":app"))
    kover(project(":data-model"))
    kover(project(":service:tomorrowio"))
    kover(project(":service:openweather"))
    kover(project(":service:openmeteo"))
    kover(project(":service:weatherapi"))
}

subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions {
            freeCompilerArgs.add("-Xannotation-default-target=param-property")
        }
    }

    // Robolectric resolves android-all runtime jars at test time, outside Gradle's
    // dependency resolution. Point every module at the Maven Central mirror.
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
        systemProperty(
            "robolectric.dependency.repo.url",
            "https://maven-central.storage-download.googleapis.com/maven2",
        )
    }
}

