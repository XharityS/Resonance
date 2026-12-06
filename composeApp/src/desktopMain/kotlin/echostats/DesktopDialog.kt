package echostats

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState

@Composable
internal actual fun EchoDialog(
    title: String,
    onClose: () -> Unit,
    height: Int,
    content: @Composable ColumnScope.() -> Unit
) {
    DialogWindow(onCloseRequest = onClose, title = title, state = rememberDialogState(width = 560.dp, height = height.dp)) {
        DialogContent(title, Modifier.fillMaxSize(), content)
    }
}
