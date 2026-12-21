package apparatus

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable // tells Compose that this function participates in building UI
fun ApparatusWorkspace() {
    // The contents of this lambda receive access to special properties, including:
    // - constraints.maxWidth
    // - constraints.maxHeight
    // - maxWidth
    // - maxHeight
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val workspaceWidth = constraints.maxWidth.toFloat()
        val workspaceHeight = constraints.maxHeight.toFloat()

        val zoneSize = (workspaceWidth * 0.14F)
            .coerceIn(72f, 104f)

            // Workspace content goes here.
    }
}
