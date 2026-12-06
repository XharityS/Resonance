package echostats

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal actual fun EchoDialog(
    title: String,
    onClose: () -> Unit,
    height: Int,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onClose) {
        DialogContent(title, Modifier.fillMaxWidth().heightIn(max = height.dp), content)
    }
}
