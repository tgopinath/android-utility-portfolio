dependencyResolutionManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}
pluginManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        gradlePluginPortal()
    }
}
rootProject.name = "build-logic"
include(":convention")
