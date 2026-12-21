package workspace

import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val Grid = Color(0xFFECEBE7)
private val Muted = Color(0xFF77756F)
private val Frame = Color(0xFFD5D3CC)

@Composable
fun WorkspaceBackdrop(
    frameInset: Dp,
    zoneSize: Dp
) {
    // Create a Convas, requesting the full space its parent allows
    Canvas(Modifier.fillMaxSize()) {
        // Convert units
        val inset = frameInset.toPx()
        val zone = zoneSize.toPx()

        // Subtle drafting grid.
        val gridSpacing = 24.dp.toPx()

        var x = 0f
        while (x < size.width) {
            drawLine(
                color = Grid,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += gridSpacing
        }

        var y = 0f
        while (y < size.height) {
            drawLine(
                color = Grid,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += gridSpacing
        }

        // Inset workspace boundary.
        drawRect(
            color = Frame,
            topLeft = Offset(inset, inset),
            size = Size(
                size.width - inset * 2,
                size.height - inset * 2
            ),
            style = Stroke(width = 1.dp.toPx())
        )

        // Dashed storage boundary.
        val dash = 6.dp.toPx()
        val gap = 5.dp.toPx()
        val storageLeft = inset + 12.dp.toPx()
        val storageTop = inset + 12.dp.toPx()

        drawRect(
            color = Muted.copy(alpha = 0.65f),
            topLeft = Offset(storageLeft, storageTop),
            size = Size(zone, zone),
            style = Stroke(
                width = 1.dp.toPx(),
                pathEffect = PathEffect
                    .dashPathEffect(floatArrayOf(dash, gap))
            )
        )
    }
}

