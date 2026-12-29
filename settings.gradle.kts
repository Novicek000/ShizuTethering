pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central, which answers CI with "429 Too Many Requests" at times.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        // Google's mirror of Maven Central, which answers CI with "429 Too Many Requests" at times.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "ShizuTethering"
include(":app")
include(":tiles")
project(":tiles").projectDir = file("ci/tiles")
