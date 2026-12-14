plugins {
    id("com.android.library")
}

// Handwriting math: layout, measuring, cleanup, letter alignment, the letter library.
// No Android APIs inside, so the unit tests run on your desktop JVM:
//   ./gradlew :handwriting:testDebugUnitTest
android {
    namespace = "dev.voidfemme.hand"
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
}
