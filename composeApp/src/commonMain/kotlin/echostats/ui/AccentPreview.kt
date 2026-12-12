package echostats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentPreview(dark: Boolean, current: Accent, choose: (Accent) -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Accent.entries.forEach { accent ->
            val colors = palette(dark, accent)
            val selected = current == accent
            val source = remember { MutableInteractionSource() }
            val focus by source.collectIsFocusedAsState()
            Column(Modifier.width(99.dp).clip(shape).background(colors.accentSurface)
                .border(if (focus || selected) 2.dp else 0.dp, if (focus) colors.text else if (selected) colors.accent else colors.accentSurface, shape)
                .selectable(selected, interactionSource = source, indication = null, role = Role.RadioButton) { choose(accent) }
                .padding(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth().height(29.dp).clip(RoundedCornerShape(9.dp)).background(colors.stage)
                    .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(7, 14, 9, 17, 12, 6).forEach { Box(Modifier.width(4.dp).height(it.dp).background(colors.signal)) }
                    if (selected) Txt(" ✓", 14, color = colors.onStage)
                }
                Txt(accent.name, 13, Modifier.align(Alignment.CenterHorizontally), color = colors.accent)
            }
        }
    }
}
