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
rootProject.name = "AndroidLib"
include(":shell")
include(":glass")
include(":log")
include(":qr")
include(":markdown")
include(":image")
include(":store")
include(":download")
include(":discovery")
