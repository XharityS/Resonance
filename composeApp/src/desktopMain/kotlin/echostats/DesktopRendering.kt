package echostats

import com.sun.jna.NativeLibrary
import com.sun.jna.Platform

private val isLinux: Boolean
    get() = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)

private val waylandSession: Boolean
    get() = isLinux &&
        (System.getenv("XDG_SESSION_TYPE").equals("wayland", ignoreCase = true) ||
            !System.getenv("WAYLAND_DISPLAY").isNullOrBlank())

internal fun configureDesktopRuntime() {
    // Skiko's Linux autodpi replaces the AWT scale property during initialization.
    // Keep an explicit JVM scale override for compositor setups that need it.
    if (isLinux && System.getProperty("skiko.linux.autodpi") == null &&
        System.getProperty("sun.java2d.uiScale") != null) {
        System.setProperty("skiko.linux.autodpi", "false")
    }
    if (!waylandSession) return

    // JDK AWT ignores ConfigureNotify on decorated windows while waiting for the
    // window manager to reparent them. XWayland WMs such as Sway do not reparent
    // client windows. AWT reads this flag via libc, before creating any windows.
    if (System.getenv("_JAVA_AWT_WM_NONREPARENTING") == null) {
        val setenv = NativeLibrary.getInstance(Platform.C_LIBRARY_NAME).getFunction("setenv")
        check(setenv.invokeInt(arrayOf<Any>("_JAVA_AWT_WM_NONREPARENTING", "1", 0)) == 0) {
            "Could not configure AWT for XWayland window resizing."
        }
    }

    if (System.getenv("SKIKO_RENDER_API") == null && System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "SOFTWARE")
    }
}
