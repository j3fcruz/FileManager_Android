pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PatronHubDevsFileManager"

include(":app")
include(":core:common")
include(":core:database")
include(":core:designsystem")
include(":core:filesystem")
include(":core:security")
include(":feature:home")
include(":feature:browser")
include(":feature:search")
include(":feature:archive")
include(":feature:network")
include(":feature:settings")
