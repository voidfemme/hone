package apparatus

import apparatus.ApparatusState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp

private val Ink = Color(0xFF1B1A17)
private val PivotRed = Color(0xFFB8382A)

@Composable
fun ApparatusSymbol(
    modifier: Modifier = Modifier,
    state: ApparatusState, // Holds the apparatus's position in the workspace (`pivotX, pivotY`)
    zoneSize: Dp
) {
    Canvas(modifier) {
        val u = size.width / ApparatusGeometry.VIEWBOX_SIZE
        // val u = size.width / ApparatusGeometry.VIEWBOX_SIZE // Local geometry value to calculate dimensions of symbol while drawing it.

        // Left bar: x=18..30, y=15..85.
        drawRect(
            color = Ink,
            topLeft = Offset(state.pivotX - 32f * u, state.pivotY - 22f * u),
            size = Size(12f * u, 70f * u)
        )

        // Right bar: x=70..82, y=15..85.
        drawRect(
            color = Ink,
            topLeft = Offset(state.pivotX + 20f * u, state.pivotY - 22f * u),
            size = Size(12f * u, 70f * u)
        )

        // Red pivot.
        drawCircle(
            color = PivotRed,
            radius = 12f * u,
            center = Offset(state.pivotX + 0f * u, state.pivotY + 0f * u)
        )

        // Downward-pointing nib.
        val triangle = Path().apply {
            moveTo(state.pivotX - 12f * u, state.pivotY + 18f * u)
            lineTo(state.pivotX + 12f * u, state.pivotY + 18f * u)
            lineTo(state.pivotX + 0f * u, state.pivotY + 47f * u)
            close()
        }

        drawPath(
            path = triangle,
            color = Ink
        )
    }
}

