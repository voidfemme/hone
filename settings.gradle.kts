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

rootProject.name = "inklab"
include(":inkcore")   // the reusable library
include(":lab")       // test app that switches between renderers
include(":handwriting") // handwriting logic, tested on the desktop
include(":notebook")    // the handwriting notebook app
