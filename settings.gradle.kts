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

rootProject.name = "hone"
include(":inkcore")   // the reusable library
include(":lab")       // test app that switches between renderers
include(":hone-core") // handwriting logic, tested on the desktop
include(":hone")    // the handwriting notebook app
