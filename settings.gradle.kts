pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Provisions the JDK 21 toolchain on machines that only have an older JDK installed.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "kingmoth"

// Modules are added as their tasks in .kiro/specs/kingmoth/tasks.md are implemented.
include(":core")
include(":protocol")
include(":server")
include(":data")
include(":feature-account")
include(":feature-fitness")
include(":feature-workout")
include(":pixel-ui")
include(":feature-modes")
include(":model-viewer")
include(":app")
