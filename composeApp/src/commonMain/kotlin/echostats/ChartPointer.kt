package echostats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp

@Composable
internal fun Modifier.chartPointer(columns: Int, onIndex: (Int?) -> Unit): Modifier {
    val update by rememberUpdatedState(onIndex)
    return pointerInput(columns) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                update(if (event.type == PointerEventType.Exit || size.width == 0) null else
                    event.changes.firstOrNull()?.let { (it.position.x / size.width * columns).toInt().coerceIn(0, columns - 1) })
            }
        }
    }
}

internal fun Modifier.heatPointer(
    cellSize: Dp,
    step: Dp,
    columns: Int,
    rows: Int,
    onIndex: (Int?) -> Unit
) = pointerInput(cellSize, step, columns, rows, onIndex) {
    val side = cellSize.toPx()
    val pitch = step.toPx()
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val position = event.changes.firstOrNull()?.position
            val index = if (event.type == PointerEventType.Exit || position == null ||
                position.x < 0f || position.y < 0f) {
                null
            } else {
                val column = (position.x / pitch).toInt()
                val row = (position.y / pitch).toInt()
                if (column in 0 until columns && row in 0 until rows &&
                    position.x - column * pitch < side && position.y - row * pitch < side) {
                    row * columns + column
                } else null
            }
            onIndex(index)
        }
    }
}
