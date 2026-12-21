package ink

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize

@Composable
fun InkLayer() {
    Canvas(Modifier.fillMaxSize()) {
        // Future ink renderer.
        // This layer is deliberately independent of the apparatus.
    }
}

