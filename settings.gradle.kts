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

rootProject.name = "VideoEditorAndroid"

include(
    ":app",
    ":core",
    ":storage",
    ":effects",
    ":transitions",
    ":audio",
    ":renderer",
    ":timeline",
    ":artificial-intelligence",
    ":editor",
)
