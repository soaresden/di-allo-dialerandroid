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
        maven("https://jitpack.io")   // libadb-android (connexion au débogage sans fil)
    }
}

rootProject.name = "Di-Allo"
include(":app")
include(":wear")   // appli montre Wear OS (clavier T9, récents)
