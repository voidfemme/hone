package apparatus

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Stable // describes the behavior of a class's properties to Compose. It's for state.
class ApparatusState {
    var pivotX by mutableFloatStateOf(64f)
    var pivotY by mutableFloatStateOf(64f)
}
