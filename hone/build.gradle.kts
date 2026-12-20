plugins {
    id("com.android.application")
}

android {
    namespace = "dev.voidfemme.hone"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.voidfemme.hone"
        // 30: the window-inset API the screens use. Your tablet runs 35.
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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
}
