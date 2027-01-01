pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Mirror for Maven Central used by buildscript/plugin classpath artifacts.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Maven Central avoids intermittent HTTP 429 rate limits
        // from repo.maven.apache.org on shared CI runners.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        mavenCentral()
        // Adds JitPack repository
        maven("https://jitpack.io")
    }
}

plugins {
    // Develocity - for Gradle build scan publishing
    // https://scans.gradle.com/
    // https://docs.gradle.com/develocity/gradle-plugin/current/
    id("com.gradle.develocity") version("4.0.2")
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

develocity {
    // configurations - https://scans.gradle.com/
    buildScan {
        termsOfUseAgree = "yes"
        termsOfUseUrl = "https://gradle.com/help/legal-terms-of-use"
    }
}

rootProject.name = "Weather Alert"
include(":data-model")
include(":service:tomorrowio")
include(":service:openweather")
include(":service:openmeteo")
include(":service:weatherapi")
include(":service:visualcrossing")
include(":app")
