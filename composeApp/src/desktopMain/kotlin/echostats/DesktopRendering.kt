package echostats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.awt.ComposeWindow
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent

private val isLinux: Boolean
    get() = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)

internal val waylandSession: Boolean
    get() = isLinux &&
        (System.getenv("XDG_SESSION_TYPE").equals("wayland", ignoreCase = true) ||
            !System.getenv("WAYLAND_DISPLAY").isNullOrBlank())

internal fun configureDesktopRenderer() {
    // Skiko's Linux autodpi replaces the AWT scale property during initialization.
    // Keep an explicit JVM scale override for compositor setups that need it.
    if (isLinux && System.getProperty("skiko.linux.autodpi") == null &&
        System.getProperty("sun.java2d.uiScale") != null) {
        System.setProperty("skiko.linux.autodpi", "false")
    }
    // The JDK 21 AWT window runs through XWayland in a Wayland session. Avoid relying
    // on GLX presentation to keep its drawing surface in sync with live window bounds.
    if (waylandSession && System.getenv("SKIKO_RENDER_API") == null &&
        System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "SOFTWARE")
    }
}

@Composable
internal fun RedrawOnWaylandResize(window: ComposeWindow) {
    DisposableEffect(window) {
        val content = window.contentPane
        val listener = object : ComponentAdapter() {
            override fun componentResized(event: ComponentEvent) {
                // Use the new content bounds, after AWT lays out the resized window.
                content.repaint()
            }
        }
        if (waylandSession) content.addComponentListener(listener)
        onDispose { content.removeComponentListener(listener) }
    }
}
