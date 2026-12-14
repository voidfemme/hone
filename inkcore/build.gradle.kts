plugins {
    id("com.android.library")
}

android {
    namespace = "dev.voidfemme.ink"
    compileSdk = 36

    defaultConfig {
        // LowLatencyCanvasView (front-buffered rendering) needs API 29.
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Front-buffered ("draw straight to the screen") rendering.
    implementation("androidx.graphics:graphics-core:1.0.4")
    // Predicts where the pen will be at the next frame.
    implementation("androidx.input:input-motionprediction:1.0.0")
    // Jetpack Ink: InProgressStrokesView, brushes, stroke rendering.
    implementation("androidx.ink:ink-authoring:1.0.0")
    implementation("androidx.ink:ink-brush:1.0.0")
    implementation("androidx.ink:ink-geometry:1.0.0")
    implementation("androidx.ink:ink-nativeloader:1.0.0")
    implementation("androidx.ink:ink-rendering:1.0.0")
    implementation("androidx.ink:ink-strokes:1.0.0")
}
