pluginManagement {
    includeBuild("build-logic")
    repositories {
        // repo.maven.apache.org returns 404 on the development network; Google's mirror of Maven Central works.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        mavenCentral()
    }
}

rootProject.name = "android-utility-portfolio"

include(
    ":shared:core",
    ":shared:design-system",
    ":shared:preferences",
    ":shared:database",
    ":shared:notifications",
    ":shared:ads",
    ":shared:analytics",
    ":shared:common-ui",
)

include(
    ":apps:calculator-hub",
    ":apps:life-organizer",
    ":apps:time-tools",
    ":apps:phone-toolkit",
    ":apps:home-assistant",
    ":apps:file-master",
)
