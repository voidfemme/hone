package workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF1BA17)
private val Muted = Color(0xFF77756F)

@Composable
fun workspaceHud(
    modifier: Modifier = Modifier,
    onStylusModeClick: () -> Unit,
    onClearInkClick: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = Color.White.copy(alpha = 0.94f),
        elevation = 3.dp
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 16.dp,
                vertical = 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = "STATE A",
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                    color = Ink
                )
                Text(
                    text = "Instrument at rest",
                    fontSize = 11.sp,
                    color = Muted
                )
            }

            TextButton(onClick = onStylusModeClick) {
                Text(
                    text = "STYLUS MODE",
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp
                )
            }

            TextButton(onClick = onClearInkClick) {
                Text(
                    text = "CLEAR INK",
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                    color = Muted
                )
            }
        }
    }
}

