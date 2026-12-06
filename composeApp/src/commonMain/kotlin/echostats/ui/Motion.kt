package echostats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

internal val Motion = compositionLocalOf { true }

@Composable
internal fun EchoEntrance(transitionKey: Any, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val animate = Motion.current
    val progress = remember(transitionKey, animate) { Animatable(if (animate) 0f else 1f) }
    val distance = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(progress) {
        if (animate) progress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
    }
    Box(modifier.graphicsLayer {
        alpha = .35f + .65f * progress.value
        translationY = distance * (1f - progress.value)
    }, content = content)
}
