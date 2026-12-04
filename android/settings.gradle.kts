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

rootProject.name = "SortView"
include(
    ":app",
    ":core:model",
    ":core:probe",
    ":core:scan",
    ":core:transfer",
    ":core:controller",
    ":data:store",
)
