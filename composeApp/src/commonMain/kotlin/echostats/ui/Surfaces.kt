package echostats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import echostats.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun LucideIcon(
    icon: DrawableResource,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = Echo.current.muted
) {
    Image(painterResource(icon), contentDescription = null, modifier.size(size), colorFilter = ColorFilter.tint(color))
}

@Composable
internal fun Card(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.clip(if (hero) EchoShape.hero else EchoShape.panel)
        .background(if (hero) Echo.current.accentSurface else Echo.current.surface)
        .padding(EchoSpace.inset), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, foot: String? = null) {
    Column(modifier.padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Txt(label, 13, muted = true, weight = FontWeight.Medium)
        Txt(value, 27, weight = FontWeight.SemiBold, numeric = true)
        if (foot != null) Txt(foot, 12, muted = true)
    }
}

@Composable
internal fun EchoLogo(modifier: Modifier = Modifier) {
    val colors = Echo.current
    Box(modifier.size(42.dp).clip(RoundedCornerShape(percent = 30)).background(colors.logo),
        contentAlignment = Alignment.Center) {
        LucideIcon(Res.drawable.lucide_audio_lines, Modifier.fillMaxSize(.62f), color = colors.accent)
    }
}

@Composable
internal fun Rule(color: Color = Echo.current.line) {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
internal fun SectionTitle(label: String, icon: DrawableResource) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        LucideIcon(icon, size = 19.dp, color = Echo.current.accent)
        Txt(label, 21, weight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(label, 14, Modifier.weight(1f), muted = true)
        Txt(value, 16, weight = FontWeight.Medium, numeric = true)
    }
}

@Composable
internal fun ActionRow(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Txt(title, 15, weight = FontWeight.SemiBold, lines = 2)
                Txt(detail, 13, muted = true)
            }
            LucideIcon(Res.drawable.lucide_chevron_right, size = 17.dp)
        }
        Rule()
    }
}
