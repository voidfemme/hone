plugins {
    id("com.android.application")
}

android {
    namespace = "dev.voidfemme.hone"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.voidfemme.hone.next"
        // 30: the window-inset API
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            // each class of tests as in a new process: fonts and colours set by one don't reach the next
            it.setForkEvery(1)
            it.maxParallelForks = 3
            // what a failed test had to say, also where only the log can be read
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            // where Robolectric gets Android itself from, when Maven Central can't be reached
            System.getenv("ROBOLECTRIC_REPO")?.let { url -> it.systemProperty("robolectric.dependency.repo.url", url) }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":inkcore"))
    implementation(project(":hone-core"))
    implementation("androidx.activity:activity:1.10.1")
    // On-device handwriting recognition. Models (~20 MB per language) download on first use.
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
    testImplementation("junit:junit:4.13.2")
    // makes up the cases for tests that say what must hold for all of them, and the smallest one that fails
    testImplementation("io.kotest:kotest-property:6.3.0")
    // runs the views on the desktop, with real drawing
    testImplementation("org.robolectric:robolectric:4.18.1")
}
