package echostats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import echostats.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource

private val primaryScreens = listOf(Screen.Overview, Screen.History, Screen.Settings)
internal val nonPrimaryScreens = Screen.entries.filterNot { it in primaryScreens }

@Composable
internal fun BottomNavigation(current: Screen, navigate: (Screen) -> Unit, more: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup().background(Echo.current.surface).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (screen in primaryScreens) {
            BottomItem(screenLabel(screen), screen.icon, screen == current, Modifier.weight(1f)) { navigate(screen) }
        }
        BottomItem(stringResource(Res.string.navigation), Res.drawable.lucide_menu,
            current in nonPrimaryScreens, Modifier.weight(1f), more)
    }
}

@Composable
private fun BottomItem(
    label: String,
    icon: DrawableResource,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colors = Echo.current
    val foreground = if (selected) colors.accent else colors.muted
    Column(
        modifier.heightIn(min = 54.dp).clip(EchoShape.pill)
            .background(if (selected) colors.selected else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick).padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        LucideIcon(icon, size = 19.dp, color = foreground)
        Txt(label, 11, weight = FontWeight.SemiBold, lines = 1, color = foreground)
    }
}

@Composable
internal fun Sidebar(state: AppState, controller: AppController, collapsed: Boolean, showCollapse: Boolean) {
    var libraryOpen by remember { mutableStateOf(true) }
    var analyticsOpen by remember { mutableStateOf(true) }
    val width by animateDpAsState(if (collapsed) 72.dp else 202.dp,
        animationSpec = if (Motion.current) spring(stiffness = 700f, dampingRatio = 1f) else snap(), label = "sidebar width")
    Column(
        Modifier.width(width).fillMaxHeight().background(Echo.current.secondary)
            .verticalScroll(rememberScrollState()).padding(horizontal = if (collapsed) 10.dp else 14.dp, vertical = 23.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 19.dp, start = if (collapsed) 0.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp, if (collapsed) Alignment.CenterHorizontally else Alignment.Start)) {
            EchoLogo()
            if (!collapsed) Txt("Resonance", 20, weight = FontWeight.SemiBold, lines = 1)
        }
        NavItem(Screen.Overview, state, collapsed, controller)
        if (!collapsed) NavGroup(stringResource(Res.string.library_group), libraryOpen) { libraryOpen = !libraryOpen }
        if (libraryOpen || collapsed) {
            for (screen in listOf(Screen.Artists, Screen.Tracks, Screen.Albums)) {
                NavItem(screen, state, collapsed, controller)
            }
        }
        if (!collapsed) NavGroup(stringResource(Res.string.analytics_group), analyticsOpen) { analyticsOpen = !analyticsOpen }
        if (analyticsOpen || collapsed) {
            for (screen in listOf(Screen.Calendar, Screen.Activity, Screen.Patterns, Screen.Discovery, Screen.Sessions, Screen.Devices, Screen.Compare)) {
                NavItem(screen, state, collapsed, controller)
            }
        }
        Spacer(Modifier.height(9.dp))
        for (screen in listOf(Screen.History, Screen.Wrapped, Screen.Settings)) {
            NavItem(screen, state, collapsed, controller)
        }
        if (showCollapse) {
            Spacer(Modifier.height(12.dp))
            EchoButton(
                stringResource(if (collapsed) Res.string.expand_sidebar else Res.string.collapse_sidebar),
                Modifier.fillMaxWidth(),
                icon = if (collapsed) Res.drawable.lucide_panel_left_open else Res.drawable.lucide_panel_left_close,
                iconOnly = collapsed
            ) { controller.preferences(state.preferences.copy(collapsed = !collapsed)) }
        }
    }
}

@Composable
private fun NavGroup(title: String, open: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(10.dp))
        .clickable(role = Role.Button, onClick = toggle).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Txt(title, 11, muted = true, weight = FontWeight.SemiBold)
        LucideIcon(if (open) Res.drawable.lucide_chevron_up else Res.drawable.lucide_chevron_down, size = 14.dp)
    }
}

@Composable
private fun NavItem(screen: Screen, state: AppState, collapsed: Boolean, controller: AppController) {
    val selected = state.route.screen == screen
    val colors = Echo.current
    val label = screenLabel(screen)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val background by animateColorAsState(
        when {
            selected -> colors.stage
            hovered -> colors.selected
            else -> Color.Transparent
        }, animationSpec = if (Motion.current) tween(170) else snap(), label = "navigation highlight"
    )
    val shape = if (collapsed) EchoShape.pill else RoundedCornerShape(8.dp, 23.dp, 23.dp, 8.dp)
    Row(Modifier.fillMaxWidth().height(40.dp).clip(shape).background(background)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .then(if (collapsed) Modifier.semantics { contentDescription = label } else Modifier)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button) { controller.navigate(screen) }
        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, if (collapsed) Alignment.CenterHorizontally else Alignment.Start)) {
        LucideIcon(screen.icon, color = if (selected) colors.signal else colors.muted)
        if (!collapsed) Txt(label, 14, lines = 1, color = if (selected) colors.onStage else colors.text,
            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
