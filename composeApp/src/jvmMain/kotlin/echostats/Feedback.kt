package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Loading() = Column(Modifier.fillMaxWidth().padding(16.dp)) {
    Txt(stringResource(Res.string.loading), muted = true)
}

@Composable
internal fun Failure(message: String) = Column(Modifier.fillMaxWidth().padding(16.dp)) {
    Txt(message, color = Echo.current.error)
}

@Composable
internal fun Empty() = Column(Modifier.fillMaxWidth().padding(16.dp)) {
    Txt(stringResource(Res.string.empty), muted = true)
}
