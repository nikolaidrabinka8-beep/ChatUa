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
        // Spotify App Remote SDK публикуется только через JitPack.
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "ChatUa"
include(":app")
