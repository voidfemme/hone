package workspace

import workspace.WorkspaceBackdrop
import workspace.workspaceHud
import ink.InkLayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Paper = Color(0xFFF8F8F6)
private val Ink = Color(0xFF1B1A17)
private val PivotRed = Color(0xFFB8382A)
private val Grid = Color(0xFFECEBE7)
private val Frame = Color(0xFFD5D3CC)
private val Muted = Color(0xFF77756F)

// ORIGIN: (0, 0) at top-left corner
// Width: the available workspace width (defined by what and where?)
// Height: the available workspace height (defined by what and where?)

@Composable
fun ApparatusWorkspace(
    onStylusModeClick: () -> Unit = {},
    onClearInkClick: () -> Unit = {}
) {
    // Create the Workspace Background Object
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
    ) {
        val frameInset = 16.dp
        val zoneSize = (minOf(maxWidth, maxHeight) * 0.14f)
            .coerceIn(72.dp, 104.dp)

        // Workspace background, grid, frame, and storage boundary.
        WorkspaceBackdrop(
            frameInset = frameInset,
            zoneSize = zoneSize
        )

        // Independent drawing layer. Ink rendering will be added here.
        InkLayer()

        // The storage zone and its apparatus are a separate visual layer.
        Box(
            modifier = Modifier
                .offset(
                    x = frameInset + 12.dp,
                    y = frameInset + 12.dp
                )
                .size(zoneSize),
            contentAlignment = Alignment.Center
        ) {}

        // Reserved for future diagnostics or technical information.
        TechnicalOverlay(
            visible = false
        )

        workspaceHud(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
            onStylusModeClick = onStylusModeClick,
            onClearInkClick = onClearInkClick
        )
    }
}
