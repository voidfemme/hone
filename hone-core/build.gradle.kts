plugins {
    id("com.android.library")
}

// Hone's core: layout, measuring, cleanup, letter alignment, the letter library.
// No Android APIs inside, so the unit tests run on your desktop JVM:
//   ./gradlew :hone-core:testDebugUnitTest
android {
    namespace = "dev.voidfemme.hone.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // InkPoint / InkStroke come from inkcore and appear in this module's API.
    api(project(":inkcore"))
    testImplementation("junit:junit:4.13.2")
    // makes up the cases for tests that say what must hold for all of them, and the smallest one that fails
    testImplementation("io.kotest:kotest-property:6.3.0")
}
