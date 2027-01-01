pluginManagement {
    repositories {
        google()
        // Copie de Maven Central tenue par Google : Maven refuse parfois les machines de GitHub (erreur 429).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "Scrouleau"
include(":core", ":app")
