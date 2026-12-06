package echostats

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object EchoSpace {
    val gutter = 16.dp
    val inset = 20.dp
}

internal object EchoShape {
    val pill = RoundedCornerShape(50)
    val panel = RoundedCornerShape(20.dp)
    val hero = RoundedCornerShape(32.dp)
    fun segment(index: Int, last: Int, seam: Dp = 5.dp): RoundedCornerShape {
        val start = if (index == 0) 24.dp else seam
        val end = if (index == last) 24.dp else seam
        return RoundedCornerShape(start, end, end, start)
    }
}

@Composable
internal fun Bento(
    wide: Boolean,
    leftWeight: Float = 1f,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EchoSpace.gutter)) {
        first(Modifier.weight(leftWeight))
        second(Modifier.weight(1f))
    } else Column(verticalArrangement = Arrangement.spacedBy(EchoSpace.gutter)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    }
}
