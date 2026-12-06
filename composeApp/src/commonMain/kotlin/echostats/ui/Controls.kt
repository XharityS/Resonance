package echostats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import echostats.resources.*
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun EchoButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: DrawableResource? = null,
    trailingIcon: DrawableResource? = null,
    iconOnly: Boolean = false,
    shape: RoundedCornerShape = EchoShape.pill,
    role: Role = Role.Button,
    onClick: () -> Unit
) {
    val colors = Echo.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val motion = Motion.current
    val background by animateColorAsState(
        when {
            !enabled -> colors.secondary
            primary -> if (hovered) colors.accent.copy(alpha = .85f) else colors.accent
            selected -> colors.selected
            hovered || pressed -> colors.line
            else -> colors.secondary
        },
        animationSpec = if (motion) tween(150) else snap(),
        label = "button surface"
    )
    val scale by animateFloatAsState(
        if (pressed && enabled && motion) .95f else 1f,
        animationSpec = if (motion) tween(150) else snap(),
        label = "button press"
    )
    val foreground = when {
        !enabled -> colors.muted
        primary -> colors.onAccent
        selected -> colors.accent
        else -> colors.text
    }
    Row(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape).background(background)
        .then(if (focused) Modifier.border(2.dp, if (primary) foreground else colors.accent, shape) else Modifier)
        .then(if (iconOnly) Modifier.semantics { contentDescription = label } else Modifier)
        .then(if (role == Role.RadioButton) Modifier.semantics { this.selected = selected } else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = role, onClick = onClick)
        .padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
        if (icon != null) LucideIcon(icon, size = 16.dp, color = foreground)
        if (!iconOnly) Txt(label, 13, weight = FontWeight.SemiBold, lines = 1, color = foreground)
        if (trailingIcon != null) LucideIcon(trailingIcon, size = 15.dp, color = foreground)
    }
}

@Composable
internal fun EchoField(
    value: String, hint: String, modifier: Modifier = Modifier, icon: DrawableResource? = null,
    onChange: (String) -> Unit
) {
    val colors = Echo.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value, onChange, modifier.heightIn(min = 42.dp),
        textStyle = TextStyle(color = colors.text, fontSize = 14.sp, fontFamily = EchoFont.current),
        singleLine = true, cursorBrush = SolidColor(colors.accent), interactionSource = interaction,
        decorationBox = { input ->
            val shape = RoundedCornerShape(12.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(colors.secondary)
                .border(1.dp, if (focused) colors.accent else colors.line, shape).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) LucideIcon(icon, size = 16.dp)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Txt(hint, muted = true, lines = 1)
                    input()
                }
            }
        }
    )
}

@Composable
internal fun <T> EchoMenu(
    label: String, items: List<T>, describe: (T) -> String, icon: DrawableResource? = null, shape: RoundedCornerShape = EchoShape.pill,
    onPick: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        EchoButton(label, selected = open, icon = icon, shape = shape,
            trailingIcon = if (open) Res.drawable.lucide_chevron_up else Res.drawable.lucide_chevron_down) { open = true }
        val offset = with(LocalDensity.current) { 48.dp.roundToPx() }
        if (open) Popup(
            alignment = Alignment.TopStart,
            offset = androidx.compose.ui.unit.IntOffset(0, offset),
            onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true)
        ) {
            val shape = RoundedCornerShape(16.dp)
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.widthIn(min = 190.dp, max = 330.dp).heightIn(max = 350.dp)
                    .clip(shape).background(Echo.current.overlay).border(1.dp, Echo.current.line, shape)
                    .padding(6.dp)
            ) {
                items(items.size) { i ->
                    EchoButton(describe(items[i]), Modifier.fillMaxWidth()) {
                        open = false
                        onPick(items[i])
                    }
                    Spacer(Modifier.height(3.dp))
                }
            }
        }
    }
}

@Composable
internal fun <T> Segments(options: List<T>, value: T, label: (T) -> String, pick: (T) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            val seam by animateDpAsState(if (value == option) 13.dp else 5.dp,
                animationSpec = if (Motion.current) spring(stiffness = 750f) else snap(), label = "segment shape")
            EchoButton(label(option), selected = value == option, role = Role.RadioButton,
                shape = EchoShape.segment(index, options.lastIndex, seam)) {
                pick(option)
            }
        }
    }
}

@Composable
internal fun EchoSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    val colors = Echo.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shift by animateDpAsState(if (checked) 19.dp else 0.dp,
        animationSpec = if (Motion.current) spring(stiffness = 850f) else snap(), label = "switch thumb")
    Box(Modifier.size(54.dp, 48.dp).clip(EchoShape.pill)
        .then(if (focused) Modifier.border(2.dp, colors.accent, EchoShape.pill) else Modifier)
        .semantics { contentDescription = label }
        .toggleable(value = checked, interactionSource = interaction, indication = null, role = Role.Switch,
            onValueChange = change), contentAlignment = Alignment.Center) {
        Box(Modifier.size(45.dp, 26.dp).clip(EchoShape.pill)
            .background(if (checked) colors.accent else colors.secondary).padding(3.dp)) {
            Box(Modifier.offset(x = shift).size(20.dp).clip(EchoShape.pill)
                .background(if (checked) colors.onAccent else colors.muted))
        }
    }
}
