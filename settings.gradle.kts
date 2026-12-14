pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Studenthelper"
include(":app")
include(":core:model")
include(":core:common")
include(":core:security")
include(":core:datastore")
include(":core:database")
include(":core:network")
include(":core:ui")
include(":core:data")
include(":feature:onboarding")
include(":feature:home")
include(":feature:tools")
include(":feature:jobs")
include(":feature:profile")
include(":feature:news")
include(":feature:assistant")
