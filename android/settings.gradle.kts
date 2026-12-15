pluginManagement {
    repositories {
        google()
        mavenCentral()
        maven(url = "https://jitpack.io")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Only the two test artifacts affected by repeated Central 429s.
        // Keep plugin resolution and production dependencies on the original repositories.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "GoogleCentralCoroutinesTest"
            content {
                includeVersion("org.jetbrains.kotlinx", "kotlinx-coroutines-test", "1.9.0")
                includeVersion("org.jetbrains.kotlinx", "kotlinx-coroutines-test-jvm", "1.9.0")
            }
        }
        mavenCentral()
        maven(url = "https://jitpack.io")
    }
}
rootProject.name = "MindUnlock"
include(":app")
