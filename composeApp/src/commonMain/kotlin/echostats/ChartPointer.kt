package echostats

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

internal fun Modifier.chartPointer(columns: Int, onIndex: (Int?) -> Unit) = pointerInput(columns) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            onIndex(if (event.type == PointerEventType.Exit || size.width == 0) null else
                event.changes.firstOrNull()?.let { (it.position.x / size.width * columns).toInt().coerceIn(0, columns - 1) })
        }
    }
}

internal fun Modifier.heatPointer(onIndex: (Int?) -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            onIndex(if (event.type == PointerEventType.Exit || size.width == 0 || size.height == 0) null else
                event.changes.firstOrNull()?.let {
                    val column = (it.position.x / size.width * 24).toInt().coerceIn(0, 23)
                    val row = (it.position.y / size.height * 7).toInt().coerceIn(0, 6)
                    row * 24 + column
                })
        }
    }
}
