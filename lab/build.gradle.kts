plugins {
    id("com.android.application")
}

android {
    namespace = "dev.voidfemme.inklab"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.voidfemme.inklab"
        minSdk = 29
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
    // ComponentActivity sets up the lifecycle owner some AndroidX views expect.
    implementation("androidx.activity:activity:1.10.1")
}
